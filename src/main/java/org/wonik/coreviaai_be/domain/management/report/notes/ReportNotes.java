package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.*;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.global.common.exception.*;
import org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;

@Service
@RequiredArgsConstructor
class ReportNotes {
    static final ZoneId SEOUL=ZoneId.of("Asia/Seoul");
    private final Clock clock;
    private final EntityManager em;
    private final ProjectAccessPolicy access;
    private final ProjectFeatureAssignmentRepository features;
    private final NoteAccessPolicy noteAccess;

    record Item(Long id, String title, Long authorId, LocalDate date, Instant updatedAt, boolean personal, boolean selectedByDefault) {}
    record Period(LocalDate start, LocalDate end) {}
    record Input(Period period,List<Source> notes,List<Instant> revisions) {}

    static NoteTag tag(Kind kind){
        return switch(kind){
            case WEEKLY -> NoteTag.WEEKLY_REPORT;
            case PROGRESS -> NoteTag.PROGRESS_REPORT;
            case MEETING -> NoteTag.MEETING;
            case RISK -> null;
        };
    }

    org.wonik.coreviaai_be.domain.project.entity.Project member(long user,long project){
        var visible=access.getVisibleProject(user,project);
        if(!access.isMember(user,project)) throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
        return visible;
    }

    private Period range(long user,long project,Kind kind,LocalDate week){
        if(kind==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        var visible=member(user,project);
        if(!features.existsByProjectIdAndFeature(project,ProjectFeature.NOTE))
            throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
        LocalDate start=visible.getStartDate();
        LocalDate today=clock.instant().atZone(SEOUL).toLocalDate();
        if(start==null)start=LocalDate.of(1900,1,1);
        LocalDate end=today;
        if(kind==Kind.WEEKLY){
            LocalDate monday=(week==null?today:week).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if(monday.isAfter(today)) throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
            if(monday.isAfter(start))start=monday;
            if(monday.plusDays(6).isBefore(today))end=monday.plusDays(6);
        }else if(week!=null)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        if(start.isAfter(end))throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        return new Period(start,end);
    }

    // 폴더와 공유 대상이 모두 일치해야 프로젝트 자료로 사용한다.
    private List<Note> query(long user,long project,Kind kind,Period p,boolean personal,
                             Long before,List<Long> ids,int limit){
        String scope=personal?
            "n.userId=:user and (n.folderId is null or exists (select f.id from NoteFolder f where f.id=n.folderId and f.projectId is null and f.userId=:user))":
            """
            exists (select f.id from NoteFolder f where f.id=n.folderId and f.projectId=:project)
            and exists (select s.id from NoteShare s where s.noteId=n.id and s.targetId=:project
                and s.shareType=org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType.PROJECT)
            """;
        var q=em.createQuery("select n from Note n join n.tags t where n.ownerType=:owner and t=:tag "
            +"and n.createdAt>=:start and n.createdAt<:end and "+scope
            +(before==null?"":" and n.id<:before")+(ids==null?"":" and n.id in :ids")+" order by n.id desc",Note.class)
            .setParameter("owner",NoteOwnerType.PERSONAL).setParameter("tag",tag(kind))
            .setParameter("start",p.start.atStartOfDay(SEOUL).toInstant())
            .setParameter("end",p.end.plusDays(1).atStartOfDay(SEOUL).toInstant())
            .setMaxResults(limit);
        if(personal)q.setParameter("user",user);else q.setParameter("project",project);
        if(before!=null)q.setParameter("before",before);
        if(ids!=null)q.setParameter("ids",ids);
        return q.getResultList().stream().filter(n->noteAccess.canRead(n,user)).toList();
    }

    @Transactional(readOnly=true)
    public List<Item> list(long user,long project,Kind kind,LocalDate week,boolean personal,Long before){
        var range=range(user,project,kind,week);
        return query(user,project,kind,range,personal,before,null,50).stream().map(n->
            new Item(n.getId(),n.getTitle(),n.getUserId(),date(n),n.getUpdatedAt(),personal,!personal)).toList();
    }

    private static LocalDate date(Note n){return n.getCreatedAt().atZone(SEOUL).toLocalDate();}

    @Transactional(readOnly=true)
    public Input load(long user,long project,Kind kind,LocalDate week,List<Long> ids){
        var p=range(user,project,kind,week);
        if(ids.isEmpty()||ids.size()>30||new HashSet<>(ids).size()!=ids.size())
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        Map<Long,Note> found=new HashMap<>();
        Set<Long> personal=new HashSet<>();
        for(boolean own:new boolean[]{true,false}){
            for(Note n:query(user,project,kind,p,own,null,ids,ids.size())){
                found.put(n.getId(),n);
                if(own)personal.add(n.getId());
            }
        }
        if(!found.keySet().containsAll(ids))throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        List<Source> sources=ids.stream().map(found::get).map(n->new Source(n.getId(),date(n),
            Objects.toString(n.getContent(),""),personal.contains(n.getId()),personal.contains(n.getId())?"작성자의 개인 노트":n.getTitle())).toList();
        LocalDate first=sources.stream().map(Source::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate last=sources.stream().map(Source::date).max(LocalDate::compareTo).orElseThrow();
        Period period=switch(kind){
            case PROGRESS -> new Period(first,p.end);
            case MEETING -> new Period(first,last);
            case RISK -> throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
            case WEEKLY -> {
                LocalDate monday=first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new Period(monday,monday.plusDays(6));
            }
        };
        return new Input(period,sources,ids.stream().map(found::get).map(Note::getUpdatedAt).toList());
    }

    private static class Counts {
        final LocalDate day;
        final int slip;
        long delayed,risk,behind,project,milestone,successor;
        Long overload;
        Counts(Object[] row){day=(LocalDate)row[1];slip=(Integer)row[2];}
        PeriodRisk.Day result(){
            return new PeriodRisk.Day(day,delayed,risk,behind,overload,project,milestone,successor,slip);
        }
    }

    @Transactional(readOnly=true)
    public PeriodRisk risk(long user,long project,Kind kind,Period period){
        if(kind==Kind.MEETING||kind==Kind.RISK)return null;
        var visible=member(user,project);
        var start=period.start();
        if(visible.getStartDate()!=null&&visible.getStartDate().isAfter(start))start=visible.getStartDate();
        var today=clock.instant().atZone(SEOUL).toLocalDate();
        var end=period.end().isAfter(today)?today:period.end();
        boolean full=access.canViewRiskDetails(user,project);
        // Match official score history. Do not load manual analysis_input or person identifiers.
        var snapshots=em.createQuery("""
            select s.id,s.baseDate,s.projectDelayDays from RiskSnapshot s
            where s.projectId=:p and s.analysisRequestedBy is null and s.baseDate between :start and :end
            and not exists (select newer.id from RiskSnapshot newer where newer.projectId=s.projectId
                and newer.analysisRequestedBy is null and newer.baseDate=s.baseDate
                and (newer.calculatedAt>s.calculatedAt or (newer.calculatedAt=s.calculatedAt and newer.id>s.id)))
            order by s.baseDate
            """,Object[].class).setParameter("p",project).setParameter("start",start).setParameter("end",end).getResultList();
        Map<Long,Counts> daily=new LinkedHashMap<>();
        snapshots.forEach(s->daily.put((Long)s[0],new Counts(s)));
        var keys=new ArrayList<>(daily.keySet());
        for(int i=0;i<keys.size();i+=500){
            var ids=keys.subList(i,Math.min(i+500,keys.size()));
            for(var row:em.createQuery("""
                select t.snapshotId,t.delayJudgment,t.impactStatus,count(t.id) from RiskTaskResult t
                where t.snapshotId in :ids group by t.snapshotId,t.delayJudgment,t.impactStatus
                """,Object[].class).setParameter("ids",ids).getResultList()){
                var d=daily.get(row[0]);
                long n=(Long)row[3];
                switch((org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment)row[1]){
                    case DELAY_OCCURRED -> d.delayed+=n;
                    case DELAY_RISK -> d.risk+=n;
                    case PROGRESS_BEHIND -> d.behind+=n;
                    default -> {}
                }
                switch((org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus)row[2]){
                    case PROJECT_END -> d.project+=n;
                    case MILESTONE -> d.milestone+=n;
                    case SUCCESSOR -> d.successor+=n;
                    default -> {}
                }
            }
            if(full)for(var row:em.createQuery("""
                select l.snapshotId,l.judgment,count(l.id) from RiskPersonLoadResult l
                where l.snapshotId in :ids group by l.snapshotId,l.judgment
                """,Object[].class).setParameter("ids",ids).getResultList()){
                var d=daily.get(row[0]);
                if(d.overload==null)d.overload=0L;
                if(row[1]==org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment.OVERLOAD_RISK)
                    d.overload+=(Long)row[2];
            }
        }
        return new PeriodRisk(start,end,daily.values().stream().map(Counts::result).toList(),full);
    }
}
