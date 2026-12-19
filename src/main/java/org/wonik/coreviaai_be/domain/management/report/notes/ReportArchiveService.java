package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.*;
import java.util.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.project.entity.type.*;
import org.wonik.coreviaai_be.domain.project.policy.*;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.*;

@Service
@RequiredArgsConstructor
class ReportArchiveService {
    private final EntityManager em;
    private final ReportNotes notes;
    private final ProjectAccessPolicy access;
    private final ProjectFeatureAssignmentRepository features;
    private final ProjectActionGate actions;
    private final NoteService service;
    private final Clock clock;
    private final org.wonik.global.audit.AuditLogger audit;

    record View(UUID id,Kind kind,String title,String body,LocalDate start,LocalDate end,
                long authorId,Instant publishedAt,Long noteId,long revision,boolean personalReview,boolean ranked,
                String serverMetrics,List<String> worklogReview,
                org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag tag,
                String format,Long snapshotId,LocalDate baseDate){
        String document(){return serverMetrics==null?body:serverMetrics+"\n"+body;}
    }
    private View view(ReportArchive a,boolean detail,long user){
        boolean full=detail&&a.kind!=Kind.MEETING&&access.canViewRiskDetails(user,a.projectId);
        return view(a,detail,full);
    }
    private View view(ReportArchive a,boolean detail,boolean full){
        return new View(a.id,a.kind,a.title,detail&&a.kind!=Kind.RISK?(full?a.body:PeriodRisk.shared(a.body)):null,a.periodStart,a.periodEnd,a.authorId,
            a.publishedAt,a.noteId,a.revision,a.publishedAt==null&&a.usedPersonal,a.ranked,detail?a.metrics:null,List.of(),ReportNotes.tag(a.kind),a.kind==Kind.RISK?"PDF":"HTML",a.riskSnapshotId,a.riskBaseDate);
    }

    @Transactional
    public View draft(long user,long project,Kind kind,LocalDate week,List<Long> ids,ReportNotes.Input input,Result result){
        return draft(user,project,kind,week,ids,input,result,null);
    }

    @Transactional
    public View draft(long user,long project,Kind kind,LocalDate week,List<Long> ids,ReportNotes.Input input,
                      Result result,AuditActor actor){
        access.requireWritable(access.getVisibleProject(user,project));
        if(!notes.load(user,project,kind,week,ids).equals(input))throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
        if(result.markdown().length()>50000)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        ReportArchive a=new ReportArchive();
        a.id=UUID.randomUUID();a.authorId=user;a.projectId=project;a.kind=kind;
        a.periodStart=input.period().start();a.periodEnd=input.period().end();
        a.title=switch(kind){case PROGRESS -> "진행 보고서";case WEEKLY -> "주간 보고서";case MEETING -> "회의록";case RISK -> throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);};
        a.title+=" · "+a.periodStart+" ~ "+a.periodEnd;
        a.body=result.markdown();a.ranked=result.ranked();a.usedPersonal=input.notes().stream().anyMatch(Source::personal);
        a.createdAt=clock.instant();
        if(kind==Kind.WEEKLY && actor!=null)audit.record(actor,org.wonik.global.audit.AuditAction.AI_WEEKLY_REPORT_REQUESTED,
            org.wonik.global.audit.AuditTargetType.PROJECT,project,
            org.wonik.global.audit.AuditChanges.create().value("startDate",input.period().start().toString())
                .value("endDate",input.period().end().toString()).value("draftReady",result.ranked()));
        em.persist(a);em.flush();return view(a,true,user);
    }

    private ReportArchive get(long user,long project,UUID id,boolean write){
        notes.member(user,project);
        // Check access before decrypting PDF bytes.
        var kinds=em.createQuery("select a.kind from ReportArchive a where a.id=:id and a.projectId=:project",Kind.class)
            .setParameter("id",id).setParameter("project",project).getResultList();
        if(kinds.isEmpty())throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        if(kinds.get(0)==Kind.RISK)requireRisk(user,project);
        ReportArchive a=em.find(ReportArchive.class,id,write?LockModeType.PESSIMISTIC_WRITE:LockModeType.NONE);
        if(a==null||a.projectId!=project||((write||a.publishedAt==null)&&a.authorId!=user))
            throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        return a;
    }

    @Transactional(readOnly=true)
    public View read(long user,long project,UUID id){return view(get(user,project,id,false),true,user);}

    @Transactional(readOnly=true)
    public List<View> list(long user,long project,Kind kind,String search,int page){
        notes.member(user,project);
        if(page<1||page>100000||search.length()>200)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        boolean risk=access.canViewRiskDetails(user,project)&&features.existsByProjectIdAndFeature(project,ProjectFeature.WBS);
        if(kind==Kind.RISK&&!risk)return List.of();
        String jpql="select a.id,a.kind,a.title,a.periodStart,a.periodEnd,a.authorId,a.publishedAt,a.noteId,a.revision,a.ranked,a.riskSnapshotId,a.riskBaseDate "
            +"from ReportArchive a where a.projectId=:project and a.publishedAt is not null "
            +(risk?"":"and a.kind<>:risk ")+(kind==null?"":"and a.kind=:kind ")
            +"and locate(lower(:search),lower(a.title))>0 order by a.publishedAt desc,a.id desc";
        var q=em.createQuery(jpql,Object[].class).setParameter("project",project).setParameter("search",search.strip());
        if(!risk)q.setParameter("risk",Kind.RISK);
        if(kind!=null)q.setParameter("kind",kind);
        return q.setFirstResult((page-1)*10).setMaxResults(10).getResultList().stream().map(row->{
            var k=(Kind)row[1];
            return new View((UUID)row[0],k,(String)row[2],null,(LocalDate)row[3],(LocalDate)row[4],
                (Long)row[5],(Instant)row[6],(Long)row[7],(Long)row[8],false,(Boolean)row[9],null,List.of(),
                ReportNotes.tag(k),k==Kind.RISK?"PDF":"HTML",(Long)row[10],(LocalDate)row[11]);
        }).toList();
    }

    @Transactional
    public View publish(long user,long project,UUID id,long revision,String title,String body,boolean confirmed){
        var a=get(user,project,id,true);
        access.requireWritable(access.getVisibleProject(user,project));
        if(a.kind==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        if(a.revision!=revision||!confirmed)throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
        if(a.metrics!=null && body.length()+a.metrics.length()+1>50000)
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        a.title=title.strip();a.body=body.strip();
        if(a.publishedAt==null)a.publishedAt=clock.instant();
        em.flush();return view(a,true,user);
    }

    private void requireRisk(long user,long project){
        access.requireRiskDetails(user,project);
        if(!features.existsByProjectIdAndFeature(project,ProjectFeature.WBS))
            throw new CustomException(ErrorCode.FEATURE_DISABLED);
    }

    @Transactional
    public View storePdf(long user,long project,long snapshot,LocalDate base,LocalDate start,LocalDate end,String title,byte[] pdf){
        notes.member(user,project);
        requireRisk(user,project);
        access.getManagedProject(user,project);
        access.requireWritable(access.getVisibleProject(user,project));
        if(pdf.length<5||pdf.length>10*1024*1024||!new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        var a=new ReportArchive();
        a.id=UUID.randomUUID();a.projectId=project;a.authorId=user;a.kind=Kind.RISK;
        a.title=title.strip();a.periodStart=start;a.periodEnd=end;
        a.riskSnapshotId=snapshot;a.riskBaseDate=base;
        a.body=Base64.getEncoder().encodeToString(pdf);
        a.createdAt=clock.instant();a.publishedAt=a.createdAt;
        em.persist(a);em.flush();return view(a,false,user);
    }

    @Transactional(readOnly=true)
    public byte[] pdf(long user,long project,UUID id){
        var a=get(user,project,id,false);
        if(a.kind!=Kind.RISK)throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        return Base64.getDecoder().decode(a.body);
    }

    @Transactional
    public void remove(long user,long project,UUID id,long revision){
        var a=get(user,project,id,true);
        if(a.publishedAt!=null)access.requireWritable(access.getVisibleProject(user,project));
        if(a.revision!=revision)throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
        em.remove(a);
    }

    @Transactional
    public Long reflect(long user,long project,UUID id,long folder,AuditActor actor){
        var a=get(user,project,id,true);
        if(a.kind==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        if(a.publishedAt==null||!features.existsByProjectIdAndFeature(project,ProjectFeature.NOTE))
            throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        access.requireWritable(access.getVisibleProject(user,project));
        actions.require(user,project,ProjectAction.NOTE_EDIT);
        if(a.noteId!=null)return service.getNote(user,a.noteId).note().getId();
        a.noteId=service.createProjectNoteIdempotent(actor,user,project,UUID.randomUUID(),
            folder,a.title,view(a,true,false).document(),ReportNotes.tag(a.kind)).id();
        em.flush();return a.noteId;
    }
}
