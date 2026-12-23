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
        String body=detail&&a.kind!=Kind.RISK?(full?a.body:PeriodRisk.shared(a.body)):null;
        if(body!=null&&full&&a.kind!=Kind.MEETING&&features.existsByProjectIdAndFeature(a.projectId,ProjectFeature.WBS))body=ReportRiskAppendix.attach(body,a.metrics);
        return new View(a.id,a.kind,a.title,body,a.periodStart,a.periodEnd,a.authorId,
            a.publishedAt,a.noteId,a.revision,a.publishedAt==null&&a.usedPersonal,a.ranked,detail&&a.kind!=Kind.RISK&&!ReportRiskAppendix.stored(a.metrics)?a.metrics:null,List.of(),ReportNotes.tag(a.kind),a.kind==Kind.RISK?"PDF":"HTML",a.riskSnapshotId,a.riskBaseDate);
    }

    @Transactional
    public View draft(long user,long project,Kind kind,LocalDate week,List<Long> ids,ReportNotes.Input input,Result result){
        return draft(user,project,kind,week,ids,input,result,null);
    }

    @Transactional
    public View draft(long user,long project,Kind kind,LocalDate week,List<Long> ids,ReportNotes.Input input,
                      Result result,AuditActor actor){
        return draft(user,project,kind,week,ids,input,result,actor,"");
    }

    @Transactional
    public View draft(long user,long project,Kind kind,LocalDate week,List<Long> ids,ReportNotes.Input input,
                      Result result,AuditActor actor,String riskSupplement){
        access.requireWritable(access.getVisibleProject(user,project));
        if(!notes.load(user,project,kind,week,ids).equals(input))throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
        if(result.markdown().length()>50000)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        ReportArchive a=new ReportArchive();
        a.id=UUID.randomUUID();a.authorId=user;a.projectId=project;a.kind=kind;
        a.periodStart=input.period().start();a.periodEnd=input.period().end();
        a.title=switch(kind){case PROGRESS -> "진행 보고서";case WEEKLY -> "주간 보고서";case MEETING -> "회의록";case RISK -> throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);};
        a.title+=" · "+a.periodStart+" ~ "+a.periodEnd;
        a.body=ReportTemplateLayout.format(kind,input.notes(),result.markdown(),
            notes.member(user,project).getName(),
            kind==Kind.PROGRESS?em.find(org.wonik.global.user.entity.User.class,user).getName():"",
            a.periodStart,a.periodEnd,LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul"))));
        if(kind!=Kind.MEETING&&access.canViewRiskDetails(user,project)){
            String annex=ReportRiskAppendix.pack(riskSupplement);
            if(annex!=null&&ReportRiskAppendix.attach(a.body,annex).length()<=50000)a.metrics=annex;
            else if(annex!=null){
                String conclusion=ReportRiskAppendix.conclusionOnly(ReportRiskAppendix.unpack(annex));
                if(!conclusion.isBlank()){
                    // Preserve the full conclusion and the source/date from
                    // the stored manual analysis when the entire annex is too large.
                    int marker=riskSupplement.lastIndexOf("### 별도 저장된 수동 리스크 분석");
                    String prefix="";
                    if(marker>=0){
                        int linkEnd=riskSupplement.indexOf("/pdf)",marker);
                        if(linkEnd>=0)prefix=riskSupplement.substring(marker,linkEnd+5)+"\n\n";
                    }
                    String reduced=ReportRiskAppendix.pack("상세 표는 원본 리스크 분석 보고서에서 확인해 주세요.\n\n"+prefix+conclusion);
                    if(reduced!=null&&ReportRiskAppendix.attach(a.body,reduced).length()<=50000)a.metrics=reduced;
                }
                if(a.metrics==null&&a.body.length()+150<50000)
                    a.metrics=ReportRiskAppendix.pack("상세 내용은 본문 한도로 원본 리스크 보고서에서 확인해 주세요.");
            }
        }
        if(a.body.length()>50000)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        a.ranked=result.ranked();a.usedPersonal=input.notes().stream().anyMatch(Source::personal);
        if(a.metrics!=null && (ReportRiskAppendix.stored(a.metrics)?ReportRiskAppendix.attach(a.body,a.metrics).length():a.body.length()+a.metrics.length()+1)>50000)
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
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
        return page(user, project, kind, search, page, 10, "LATEST").items();
    }

    record ReportPage(List<View> items, long totalElements, long totalPages, int page, int size, String sort) {}

    @Transactional(readOnly=true)
    public ReportPage page(long user, long project, Kind kind, String search, int page, int size, String sort) {
        notes.member(user, project);
        if (page < 1 || page > 100000 || search == null || search.length() > 200
                || (size != 10 && size != 20 && size != 50)
                || (!"LATEST".equals(sort) && !"OLDEST".equals(sort))) {
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        }
        boolean risk = access.canViewRiskDetails(user, project)
                && features.existsByProjectIdAndFeature(project, ProjectFeature.WBS);
        if (kind == Kind.RISK && !risk) return new ReportPage(List.of(), 0, 0, page, size, sort);

        // 총 건수에도 본문 조회와 같은 권한 및 검색 조건을 적용한다.
        String filter = " from ReportArchive a where a.projectId=:project and a.publishedAt is not null"
                + (risk ? "" : " and a.kind<>:risk") + (kind == null ? "" : " and a.kind=:kind")
                + " and locate(lower(:search),lower(a.title))>0";
        String fields = "select a.id,a.kind,a.title,a.periodStart,a.periodEnd,a.authorId,a.publishedAt,"
                + "a.noteId,a.revision,a.ranked,a.riskSnapshotId,a.riskBaseDate";
        String order = "OLDEST".equals(sort) ? " order by a.publishedAt asc,a.id asc"
                : " order by a.publishedAt desc,a.id desc";
        var count = em.createQuery("select count(a)" + filter, Long.class);
        var rows = em.createQuery(fields + filter + order, Object[].class);
        for (Query query : List.<Query>of(count, rows)) {
            query.setParameter("project", project).setParameter("search", search.strip());
            if (!risk) query.setParameter("risk", Kind.RISK);
            if (kind != null) query.setParameter("kind", kind);
        }
        long total = count.getSingleResult();
        var items = rows.setFirstResult((page - 1) * size).setMaxResults(size).getResultList().stream().map(row -> {
            var k=(Kind)row[1];
            return new View((UUID)row[0],k,(String)row[2],null,(LocalDate)row[3],(LocalDate)row[4],
                (Long)row[5],(Instant)row[6],(Long)row[7],(Long)row[8],false,(Boolean)row[9],null,List.of(),
                ReportNotes.tag(k),k==Kind.RISK?"PDF":"HTML",(Long)row[10],(LocalDate)row[11]);
        }).toList();
        return new ReportPage(items, total, (total + size - 1) / size, page, size, sort);
    }

    @Transactional
    public View publish(long user,long project,UUID id,long revision,String title,String body,boolean confirmed){
        var a=get(user,project,id,true);
        access.requireWritable(access.getVisibleProject(user,project));
        if(a.kind==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        if(a.revision!=revision||!confirmed)throw new CustomException(ErrorCode.REQUEST_ID_CONFLICT);
        String editable=ReportRiskAppendix.stored(a.metrics)?ReportRiskAppendix.without(body):body;
        if(ReportRiskAppendix.stored(a.metrics)&&editable.contains(ReportRiskAppendix.unpack(a.metrics)))
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        if(a.metrics!=null && (ReportRiskAppendix.stored(a.metrics)?ReportRiskAppendix.attach(editable,a.metrics).length():editable.length()+a.metrics.length()+1)>50000)
            throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        // 리스크 상세 권한이 없는 작성자는 가린 본문(shared)을 받으므로 그 본문 그대로면 수정이 아니다.
        if(a.publishedAt==null)a.modified=!editable.strip().equals(a.body.strip())
            &&!editable.strip().equals(PeriodRisk.shared(a.body).strip());
        a.title=title.strip();a.body=editable.strip();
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
        return storePdf(user,project,snapshot,base,start,end,title,pdf,"");
    }

    @Transactional
    public View storePdf(long user,long project,long snapshot,LocalDate base,LocalDate start,LocalDate end,String title,byte[] pdf,String riskMarkdown){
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
        a.metrics=ReportRiskAppendix.pack(riskMarkdown);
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
        if(a.publishedAt==null||!features.existsByProjectIdAndFeature(project,ProjectFeature.NOTE))
            throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
        access.requireWritable(access.getVisibleProject(user,project));
        actions.require(user,project,ProjectAction.NOTE_EDIT);
        if(a.noteId!=null)return service.getNote(user,a.noteId).note().getId();
        // 프로젝트 노트는 상세 리스크 권한 없이도 열릴 수 있다. 상세 데이터와 사용자 지정 제목은 복제하지 않는다.
        boolean risk = a.kind == Kind.RISK;
        String title = risk ? "AI 리스크 분석 보고서 · " + a.riskBaseDate : a.title;
        String content = risk ? "분석 기준일: " + a.riskBaseDate + "\n\n분석 기간: " + a.periodStart + " ~ " + a.periodEnd
                + "\n\n[원본 PDF 보기](/api/projects/" + project + "/note-reports/" + a.id + "/pdf)"
                + "\n\n원본을 열려면 프로젝트 리스크 상세 조회 권한이 필요합니다."
                : view(a,true,false).document();
        a.noteId=service.createProjectNoteIdempotent(actor,user,project,UUID.randomUUID(),
            folder,title,content,ReportNotes.tag(a.kind)).id();
        em.flush();return a.noteId;
    }
}
