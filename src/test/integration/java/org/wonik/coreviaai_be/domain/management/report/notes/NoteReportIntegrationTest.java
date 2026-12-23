package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import java.time.LocalDate;
import org.wonik.coreviaai_be.domain.management.risk.entity.*;
import org.wonik.coreviaai_be.domain.management.risk.repository.*;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.global.common.exception.CustomException;
import static org.junit.jupiter.api.Assertions.*;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.Kind.PROGRESS;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoteReportIntegrationTest extends ReportRiskFixture {
    @Autowired NoteService notes;
    @Autowired ReportNotes sources;
    @Autowired ReportArchiveService archive;

    @Autowired tools.jackson.databind.ObjectMapper reportMapper;

    @Test void threeFinalReportsOffline() throws Exception {
        var batch=prepareCases(notes);
        long me=creator.getId();
        var folder=java.nio.file.Path.of("build","reports","SCRUM154-three-offline");
        java.nio.file.Files.createDirectories(folder);
        for(int index:List.of(5,3,2)){
            var selected=batch.selections().get(index-1);
            var c=selected.scenario();
            var input=sources.load(me,batch.project(),c.kind(),selected.week(),selected.ids());
            var facts=ReportEvidence.extract(c.kind(),input.notes());
            var risk=sources.risk(me,batch.project(),c.kind(),input.period());
            if(c.kind()!=ReportEvidence.Kind.MEETING){
                var pdf=new java.io.ByteArrayOutputStream();
                try(var doc=new org.apache.pdfbox.pdmodel.PDDocument()){
                    doc.addPage(new org.apache.pdfbox.pdmodel.PDPage());
                    doc.save(pdf);
                }
                var day=risk.days().get(risk.days().size()-1).date();
                var prediction=org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(day);
                // Synthetic archive-only sidecar; not a real manual analysis or model call.
                archive.storePdf(me,batch.project(),100000L+risk.latestSnapshotId(),day,prediction.startDate(),prediction.endDate(),
                    "테스트 전용 저장 수동 분석",pdf.toByteArray(),
                    "### 테스트 전용 수동 분석 자료\n\n- 모의 대응 결과: 지원 인력 투입은 가상 검토입니다.\n\n### 결론 — 종합 판단 및 후속 조치\n\n- 모의 분석 의견: 실제 적용 전 조건 확인이 필요합니다.\n- PM 후속 조치: 가용 공수를 확인해 주세요.");
            }
            var supplement=sources.riskSupplement(me,batch.project(),c.kind(),input.period(),risk);
            // Simulated source selections, not actual external AI requests.
            var highs=facts.stream().map(f->new ReportEvidence.Highlight(List.of(f.id()),"KEEP")).toList();
            var answer=new ReportEvidence.Answer(highs,risk==null?List.of():List.copyOf(risk.lines().keySet()));
            var result=ReportEvidence.summarize(c.kind(),input.notes(),facts,answer,risk);
            var view=archive.draft(me,batch.project(),c.kind(),selected.week(),selected.ids(),input,result,null,supplement);
            String md=view.body();
            assertNull(view.serverMetrics());
            assertFalse(md.contains("제외표식"));
            assertTrue(md.contains(c.kind()==ReportEvidence.Kind.MEETING?"## 핵심 요약":c.kind()==ReportEvidence.Kind.WEEKLY?"## 이번 주 요약":"## 누적 진행 현황"));
            if(c.kind()==ReportEvidence.Kind.MEETING)assertFalse(md.contains(ReportRiskAppendix.HEADING));
            else {
                assertTrue(md.contains(ReportRiskAppendix.HEADING));
                assertTrue(md.contains("테스트 전용 비공개 업무명"));
                assertTrue(md.contains("200%")&&md.contains("-99%p"));
                assertTrue(md.contains("모의 분석 의견")&&md.contains("저장된 원본 PDF 열기")&&md.contains("결론 — 종합 판단 및 후속 조치")&&md.contains("PM 후속 조치"));
                assertTrue(md.indexOf(ReportRiskAppendix.HEADING)<md.indexOf("## 참조 자료"));
                assertTrue(ReportRiskAppendix.without(md).contains("## 참조 자료"));
                assertFalse(ReportRiskAppendix.without(md).contains("모의 분석 의견"));
                assertFalse(ReportRiskAppendix.without(md).contains("테스트 전용 비공개 업무명"));
                var saved=archive.publish(me,batch.project(),view.id(),view.revision(),"검토본",md,true);
                assertEquals(md,saved.body());
                long noteFolder=notes.listProjectFolders(me,batch.project()).get(0).getId();
                var actor=new org.wonik.global.audit.AuditActor(me,"127.0.0.1");
                long copy=archive.reflect(me,batch.project(),saved.id(),noteFolder,actor);
                var content=notes.getNote(me,copy).note().getContent();
                assertFalse(content.contains("테스트 전용 비공개 업무명")||content.contains(ReportRiskAppendix.HEADING)||content.contains("모의 분석 의견"));
            }
            java.nio.file.Files.writeString(folder.resolve(c.kind()+".md"),md);
            java.nio.file.Files.writeString(folder.resolve(c.kind()+".html"),ReportHtml.render(c.title(),md,ReportNotes.tag(c.kind()).name()));
        }
    }

    @Test void bulkReportInputsOffline() throws Exception {
        var batch=prepareCases(notes,bulkScenarios());
        var folder=java.nio.file.Path.of("build/reports/SCRUM154-bulk-readable-offline");
        java.nio.file.Files.createDirectories(folder);
        for(var selected:batch.selections()){
            var c=selected.scenario();
            var input=sources.load(creator.getId(),batch.project(),c.kind(),selected.week(),selected.ids());
            var facts=ReportEvidence.extract(c.kind(),input.notes());
            int chars=facts.stream().mapToInt(f->f.text().length()).sum();
            assertTrue(chars>=4500&&chars<=16000,c.kind()+" chars="+chars);
            assertTrue(facts.size()<=300&&facts.size()>=40);
            var risk=sources.risk(creator.getId(),batch.project(),c.kind(),input.period());
            // No ReportRanker and no external model call.
            var result=ReportEvidence.summarize(c.kind(),input.notes(),facts,null,risk);
            var supplement=sources.riskSupplement(creator.getId(),batch.project(),c.kind(),input.period(),risk);
            var draft=archive.draft(creator.getId(),batch.project(),c.kind(),selected.week(),selected.ids(),input,result,null,supplement);
            if(c.kind()!=ReportEvidence.Kind.MEETING)assertTrue(draft.body().contains(ReportRiskAppendix.HEADING));
            assertTrue(BulkReportCases.required(c.kind(),draft.body()),c.kind()+" required facts");
            assertTrue(draft.body().contains("### 1."),c.kind()+" grouped sections");
            if(c.kind()==ReportEvidence.Kind.MEETING)assertTrue(draft.body().contains("안건 · 거래처 연동")&&draft.body().contains("안건 · 발주서 등록"));
            else assertTrue(draft.body().contains("**안내서 배포 완료:**"),c.kind()+" shared predicate");
            assertFalse(draft.body().contains("현장 직원이 화면을 쉽게 이해하고 작업 중에 참고할 수 있도록"),c.kind()+" repeated background");
            if(c.kind()!=ReportEvidence.Kind.MEETING)
                assertTrue(draft.body().contains("70% 〔자료 1〕 / 85% 〔자료 2〕")||
                    draft.body().contains("85% 〔자료 2〕 / 70% 〔자료 1〕"));
            java.nio.file.Files.writeString(folder.resolve(c.kind()+".md"),draft.body());
            java.nio.file.Files.writeString(folder.resolve(c.kind()+".html"),ReportHtml.render(c.title(),draft.body(),ReportNotes.tag(c.kind()).name()));
            System.out.println("BULK_OFFLINE "+c.kind()+" notes="+selected.ids().size()+" facts="+facts.size()+" chars="+chars
                +" overviewChars="+BulkReportCases.overviewChars(draft.body()));
        }
    }

    @Test void selectManyNotesWithDifferentOwners() throws Exception {
        assertEquals(7,prepareCases(notes).selections().size());
    }

    @Test void groundedJsonResponse() {
        var answer=ReportRanker.parse(reportMapper,"""
            {"highlights":[{"ids":[1],"summary":"입고 조회 60%"}],"riskIds":["R1"]}
            """);
        var today=java.time.LocalDate.of(2026,12,19);
        var risk=new PeriodRisk(today,today,List.of(new PeriodRisk.Day(today,1,0,0,null,0,0,0,0)),false);
        var entries=List.of(new ReportEvidence.Source(1,today,"입고 조회 60%",true));
        var result=ReportEvidence.summarize(PROGRESS,entries,ReportEvidence.extract(PROGRESS,entries),answer,risk);
        assertTrue(result.combined()&&result.ranked());
        assertTrue(result.markdown().contains("지연 발생 1건"));
    }

    @Test void strictJsonTypesWithoutModelCall(){
        var valid=ReportRanker.parse(reportMapper,"""
            {"highlights":[{"ids":[1],"summary":"KEEP"},{"ids":["2"],"summary":"KEEP"},
            {"ids":[3.0],"summary":"KEEP"},{"ids":[4],"summary":{"text":"KEEP"}},
            {"ids":[5,6],"summary":"KEEP"}],"riskIds":["R1"]}
            """);
        assertNotNull(valid);
        assertEquals(List.of(new ReportEvidence.Highlight(List.of(1),"KEEP")),valid.highlights());
        assertNull(ReportRanker.parse(reportMapper,"""
            {"highlights":[],"riskIds":"R1"}
            """));
        assertThrows(RuntimeException.class,()->ReportRanker.parse(reportMapper,"""
            {"highlights":[],"riskIds":[]} {"highlights":[],"riskIds":[]}
            """));
        assertThrows(RuntimeException.class,()->ReportRanker.parse(reportMapper,"""
            {"highlights":[],"riskIds":[],"riskIds":["R1"]}
            """));
    }

    @Test void usesOnlyOfficialResultsForThisProjectAndPeriod() throws Exception {
        clock.setInstant(java.time.Instant.now());
        var today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        var cfg=new LinkedHashMap<>(validCreateBody("NRPT004"));
        cfg.put("startDate",today.minusDays(28).toString());
        cfg.put("endDate",today.plusDays(60).toString());
        cfg.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long p=createProject(cfg);
        var other=new LinkedHashMap<>(validCreateBody("NRPT005"));
        other.put("startDate",today.minusDays(28).toString());
        other.put("endDate",today.plusDays(60).toString());
        other.put("features",cfg.get("features"));
        long q=createProject(other);
        long me=creator.getId();
        long task=fixtureTask(p,today);
        snapshot(q,today,fixtureTask(q,today),15,1439,true);
        snapshot(p,today.minusDays(2),task,16,1400,true);
        snapshot(p,today.minusDays(1),task,4,1400,false);
        snapshot(p,today,task,17,1401,false);
        snapshot(p,today,task,2,1439,true);
        snapshot(p,today.plusDays(1),task,18,144,false);
        riskSnapshots.saveAndFlush(new RiskSnapshot(p,today,clock.instant().plusSeconds(86400),"V1",
            today.plusDays(30),today.plusDays(53),23,0,null,null,
            org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(today),me,"{}"));
        var span=new ReportNotes.Period(today.minusDays(1),today.plusDays(1));
        var risk=sources.risk(me,p,PROGRESS,span);
        assertEquals(today,risk.end());
        assertEquals(2,risk.days().size());
        assertEquals(2,risk.days().get(1).slip());
        assertTrue(risk.detail().contains("기간 중 최대 4일"));
        assertTrue(risk.detail().contains("과부하 위험 1명"));
        assertTrue(risk.detail().contains("지연 발생 1건"));
        assertNull(sources.risk(me,p,ReportEvidence.Kind.MEETING,span));
        assertFalse(sources.risk(me,p,ReportEvidence.Kind.WEEKLY,
            new ReportNotes.Period(today.minusDays(20),today.minusDays(10))).available());
        var n=notes.createNote(me,null,"요약","## 진행 현황\n입고 조회 60%",Set.of(NoteTag.PROGRESS_REPORT));
        var response=readResponse(postJson(PROJECTS+"/"+p+"/note-reports/drafts",loginAs(creator),
            body("kind","PROGRESS","noteIds",List.of(n.getId()))));
        String md=text(response.get("body"));
        assertTrue(md.contains("입고 조회 진척률은 60%입니다.")&&md.contains("프로젝트 예상 지연 2일"));
        assertFalse(ReportRiskAppendix.without(md).contains("테스트 전용 비공개 업무명")||md.contains("기간 중 최대 4일"));
        assertTrue(md.contains(ReportRiskAppendix.HEADING)&&md.contains("테스트 전용 비공개 업무명"));
    }

    @Test void privateSourceAndIndependentProjectCopy() throws Exception {
        clock.setInstant(java.time.Instant.now());
        var config=new LinkedHashMap<>(validCreateBody("NRPT001"));
        config.put("startDate","2026-01-01");
        config.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long p=createProject(config);
        long me=creator.getId(), other=developer.getId();
        var source=notes.createNote(me,null,"비공개 원본","## 진행 현황\n- 통합 테스트 70%",Set.of(NoteTag.PROGRESS_REPORT));
        var ids=List.of(source.getId());
        assertThrows(CustomException.class,()->sources.load(other,p,PROGRESS,null,ids));
        assertThrows(CustomException.class,()->sources.list(outsider.getId(),p,PROGRESS,null,true,null));
        assertThrows(CustomException.class,()->sources.load(me,p,ReportEvidence.Kind.MEETING,null,ids));
        var input=sources.load(me,p,PROGRESS,null,ids);
        var facts=ReportEvidence.extract(PROGRESS,input.notes());
        var draft=archive.draft(me,p,PROGRESS,null,ids,input,ReportEvidence.render(PROGRESS,input.notes(),facts,"1"));
        assertTrue(draft.personalReview());
        assertEquals(NoteTag.PROGRESS_REPORT,draft.tag());
        assertFalse(draft.body().contains("비공개 원본"));
        assertThrows(CustomException.class,()->archive.read(other,p,draft.id()));
        assertThrows(CustomException.class,()->archive.publish(me,p,draft.id(),draft.revision(),"보고서","내용",false));
        var saved=archive.publish(me,p,draft.id(),draft.revision(),"보고서",draft.body(),true);
        assertEquals(saved.body(),archive.read(other,p,saved.id()).body());
        assertFalse(reportModified(saved.id()));
        var edited=archive.draft(me,p,PROGRESS,null,ids,input,ReportEvidence.render(PROGRESS,input.notes(),facts,"1"));
        edited=archive.publish(me,p,edited.id(),edited.revision(),"수정 저장",edited.body()+"\n- 직접 보완",true);
        assertTrue(reportModified(edited.id()));
        assertEquals(NoteTag.PROGRESS_REPORT,archive.read(other,p,saved.id()).tag());
        assertEquals(NoteTag.PROGRESS_REPORT,archive.list(me,p,PROGRESS,"보고서",1).get(0).tag());
        assertTrue(ReportHtml.render(saved.title(),saved.body(),saved.tag().name()).contains("통합 테스트 진척률은 70%입니다."));
        assertThrows(CustomException.class,()->archive.publish(other,p,saved.id(),saved.revision(),"변경","본문",true));
        assertTrue(sources.list(me,p,PROGRESS,null,false,null).isEmpty());
        long folder=notes.listProjectFolders(me,p).get(0).getId();
        var cookie=loginAs(creator);
        String path=PROJECTS+"/"+p+"/note-reports/"+saved.id()+"/note";
        long copy=readResponse(postJson(path,cookie,body("folderId",folder))).asLong();
        assertEquals(copy,readResponse(postJson(path,cookie,body("folderId",folder))).asLong());
        assertTrue(notes.getNote(me,copy).note().getTags().contains(NoteTag.PROGRESS_REPORT));
        notes.updateNote(me,copy,"재작성","개발 90%",null);
        assertEquals("개발 90%",sources.load(other,p,PROGRESS,null,List.of(copy)).notes().get(0).body());
        assertEquals(saved.body(),archive.read(me,p,saved.id()).body());
    }

    /** NFR-11 수정률: 처음 저장할 때 AI 초안 본문을 고쳤는지 */
    private boolean reportModified(UUID id){
        return Boolean.TRUE.equals(fixtureDb.queryForObject("select modified from project_note_reports where id=?",Boolean.class,id));
    }

    @Test void pageFiltersAndStableOrdering() throws Exception {
        clock.setInstant(java.time.Instant.now());
        var today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        var cfg=new LinkedHashMap<>(validCreateBody("NRPT913"));
        cfg.put("startDate",today.minusDays(28).toString());
        cfg.put("endDate",today.plusDays(60).toString());
        cfg.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long p=createProject(cfg), me=creator.getId();
        var period=org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(today);
        byte[] fixture="%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for(int i=0;i<14;i++) archive.storePdf(me,p,100L+i,today,period.startDate(),period.endDate(),
            i==13?"다른 제목":"회귀 "+i,fixture);
        var first=archive.page(me,p,null,"회귀",1,10,"LATEST");
        var second=archive.page(me,p,null,"회귀",2,10,"LATEST");
        assertEquals(13L,first.totalElements());
        assertEquals(2L,first.totalPages());
        assertEquals(10,first.items().size());
        assertEquals(3,second.items().size());
        var ids=new ArrayList<UUID>();
        first.items().forEach(v->ids.add(v.id()));
        second.items().forEach(v->ids.add(v.id()));
        assertEquals(13,new HashSet<>(ids).size());
        Collections.reverse(ids);
        var oldest=archive.page(me,p,ReportEvidence.Kind.RISK,"회귀",1,20,"OLDEST");
        assertEquals(ids,oldest.items().stream().map(v->v.id()).toList());
        assertEquals(0L,archive.page(me,p,PROGRESS,"회귀",1,50,"LATEST").totalElements());
        assertThrows(CustomException.class,()->archive.page(me,p,null,"",1,11,"LATEST"));
        assertThrows(CustomException.class,()->archive.page(me,p,null,"",1,10,"OTHER"));
        assertThrows(CustomException.class,()->archive.page(me,p,null,"",0,10,"LATEST"));
        assertThrows(CustomException.class,()->archive.page(outsider.getId(),p,null,"",1,10,"LATEST"));
        var json=readResponse(getAs(loginAs(creator),PROJECTS+"/"+p+"/note-reports/page?kind=RISK&size=50"));
        assertEquals(14L,json.get("totalElements").asLong());
        assertEquals(1L,json.get("totalPages").asLong());
        assertEquals(14,json.get("items").size());
    }

    @Test void savedPdfIsImmutableAndRestricted() throws Exception {
        clock.setInstant(java.time.Instant.now());
        var today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        var cfg=new LinkedHashMap<>(validCreateBody("NRPT006"));
        cfg.put("startDate",today.minusDays(28).toString());
        cfg.put("endDate",today.plusDays(60).toString());
        cfg.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long p=createProject(cfg),me=creator.getId();
        var bytes=new java.io.ByteArrayOutputStream();
        try(var document=new org.apache.pdfbox.pdmodel.PDDocument()){
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            document.save(bytes);
        }
        var period=org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(today);
        var saved=archive.storePdf(me,p,123L,today,period.startDate(),period.endDate(),"리스크 검증",bytes.toByteArray(),"### 검증된 수동 상세\n권한 제한 테스트 내용");
        assertEquals(ReportEvidence.Kind.RISK,saved.kind());
        assertNull(saved.tag());
        assertNull(saved.body());
        assertNull(saved.serverMetrics());
        assertEquals("PDF",saved.format());
        assertEquals(today,saved.baseDate());
        assertEquals(Long.valueOf(123L),saved.snapshotId());
        assertArrayEquals(bytes.toByteArray(),archive.pdf(me,p,saved.id()));
        assertThrows(CustomException.class,()->archive.pdf(outsider.getId(),p,saved.id()));
        assertThrows(CustomException.class,()->archive.publish(me,p,saved.id(),saved.revision(),"수정","본문",true));
        long folder=notes.listProjectFolders(me,p).get(0).getId();
        var actor=new org.wonik.global.audit.AuditActor(me,"127.0.0.1");
        assertThrows(CustomException.class,()->archive.reflect(outsider.getId(),p,saved.id(),folder,actor));
        assertNull(archive.read(me,p,saved.id()).noteId());
        Long copy=archive.reflect(me,p,saved.id(),folder,actor);
        assertEquals(copy,archive.reflect(me,p,saved.id(),folder,actor));
        assertEquals(copy,archive.read(me,p,saved.id()).noteId());
        var note=notes.getNote(me,copy).note();
        assertTrue(note.getContent().contains("/api/projects/"+p+"/note-reports/"+saved.id()+"/pdf"));
        assertFalse(note.getContent().contains(Base64.getEncoder().encodeToString(bytes.toByteArray())));
        assertFalse(note.getTitle().contains(saved.title()));
        assertTrue(note.getTags().isEmpty());
        assertEquals(saved.id(),archive.list(me,p,null,"리스크",1).get(0).id());
        assertTrue(archive.list(me,p,PROGRESS,"리스크",1).isEmpty());
        assertThrows(CustomException.class,()->sources.list(me,p,ReportEvidence.Kind.RISK,null,true,null));
        var cookie=loginAs(creator);
        var response=getAs(cookie,PROJECTS+"/"+p+"/note-reports/"+saved.id()+"/pdf").andReturn().getResponse();
        assertEquals(200,response.getStatus());
        var dates=readResponse(getAs(cookie,PROJECTS+"/"+p+"/note-reports/risk-period"));
        assertEquals(today.toString(),dates.get("asOf").asString());
        assertEquals(period.startDate().toString(),dates.get("start").asString());
        assertArrayEquals(bytes.toByteArray(),response.getContentAsByteArray());
        notes.deleteNote(me,copy);
        assertNull(archive.read(me,p,saved.id()).noteId());
        assertNotEquals(copy,archive.reflect(me,p,saved.id(),folder,actor));
    }

    @Test void memberCanSelectOnlyMatchingNotes() throws Exception {
        clock.setInstant(java.time.Instant.now());
        var today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        var cfg=new LinkedHashMap<>(validCreateBody("NRPT002"));
        cfg.put("startDate",today.minusDays(28).toString());
        cfg.put("endDate",today.plusDays(60).toString());
        cfg.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long p=createProject(cfg),user=developer.getId();
        var cookie=loginAs(developer);
        for(var kind:List.of(ReportEvidence.Kind.MEETING,PROGRESS,ReportEvidence.Kind.WEEKLY)){
            var tag=ReportNotes.tag(kind);
            var note=notes.createNote(user,null,"내 노트","선택한 자료",Set.of(tag));
            var other=notes.createNote(creator.getId(),null,"개인","다른 개인 자료",Set.of(tag));
            var wrong=notes.createNote(user,null,"다른 태그","태그 불일치",Set.of(NoteTag.WORKLOG));
            var omit=notes.createNote(user,null,"미선택","선택 제외 자료",Set.of(tag));
            var list=sources.list(user,p,kind,null,true,null);
            assertTrue(list.stream().anyMatch(n->n.id().equals(note.getId())&&!n.selectedByDefault()));
            assertTrue(list.stream().noneMatch(n->n.id().equals(wrong.getId())||n.id().equals(other.getId())));
            for(List<Long> ids:List.of(List.<Long>of(),List.of(other.getId()),List.of(note.getId(),wrong.getId())))
                assertThrows(CustomException.class,()->sources.load(user,p,kind,null,ids));
            if(kind==ReportEvidence.Kind.WEEKLY)
                assertThrows(CustomException.class,()->sources.load(user,p,kind,today.plusWeeks(1),List.of(note.getId())));
            var response=readResponse(postJson(PROJECTS+"/"+p+"/note-reports/drafts",cookie,
                body("kind",kind.name(),"noteIds",List.of(note.getId()))));
            var view=archive.read(user,p,UUID.fromString(response.get("id").asString()));
            assertNull(view.serverMetrics());
            assertTrue(view.worklogReview().isEmpty());
            assertTrue(view.body().contains("선택한 자료"));
            assertFalse(view.body().contains("선택 제외 자료"));
            assertFalse(view.body().contains("다른 개인 자료"));
            assertFalse(view.body().contains("## 서버 집계"));
            assertTrue(view.personalReview());
            archive.publish(user,p,view.id(),view.revision(),"검토본",view.body(),true);
        }
    }
}

abstract class ReportRiskFixture extends ProjectApiTestSupport {
    @Autowired RiskSnapshotRepository riskSnapshots;
    @Autowired RiskTaskResultRepository riskTasks;
    @Autowired RiskPersonLoadResultRepository riskLoads;
    @Autowired ReportNotes reportInputs;

    long fixtureTask(long project,LocalDate date) throws Exception {
        return readResponse(postJson(PROJECTS+"/"+project+"/wbs/tasks",loginAs(creator),
            withRequestId(body("name","테스트 전용 비공개 업무명","assigneeUserId",developer.getId(),
                "startDate",date.minusDays(7).toString(),"endDate",date.minusDays(1).toString()))))
            .get("taskId").asLong();
    }
    void snapshot(long project,LocalDate date,long task,int slip,int minute,boolean overload){
        var end=date.plusDays(30);
        var instant=date.atStartOfDay(ReportNotes.SEOUL).plusMinutes(minute).toInstant();
        var snapshot=riskSnapshots.saveAndFlush(new RiskSnapshot(project,date,instant,"V1",end,end.plusDays(slip),slip,1,null,null,
            org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(date),null,null));
        var z=java.math.BigDecimal.ZERO;
        var one=java.math.BigDecimal.ONE;
        riskTasks.saveAndFlush(new RiskTaskResult(snapshot.getId(),task,
            slip>0?DelayJudgment.DELAY_OCCURRED:DelayJudgment.DELAY_RISK,
            slip>0?ImpactStatus.PROJECT_END:ImpactStatus.MILESTONE,
            5,5,0,new java.math.BigDecimal("100"),new java.math.BigDecimal("-99"),new java.math.BigDecimal("0.01"),new java.math.BigDecimal("0.99"),z,new java.math.BigDecimal("0.99"),null,true,1,1,date.plusDays(1),1,0,0,0,slip,1,ImpactCause.SELF_DELAY));
        riskLoads.saveAndFlush(new RiskPersonLoadResult(snapshot.getId(),developer.getId(),
            overload?one.add(one):one,one,overload?one:z,new java.math.BigDecimal(overload?"200":"100"),
            overload?OverloadJudge.Judgment.OVERLOAD_RISK:OverloadJudge.Judgment.NORMAL));
    }
    record Scenario(int number, ReportEvidence.Kind kind,String title,List<String> bodies) {}
    static List<Scenario> scenarios(){
        var m=ReportEvidence.Kind.MEETING;
        var p=ReportEvidence.Kind.PROGRESS;
        var w=ReportEvidence.Kind.WEEKLY;
        return List.of(
            new Scenario(1,m,"출고 검증 회의",List.of(
                "## 참석자\n기획팀, 개발팀\n## 안건\n출고 검증",
                "## 논의 내용\n배포일 검토\n야간 출고 중단 시간 확인 요청",
                "## 결정 사항\n검수 범위 확정",
                "## 주요 논의 내용\n출고 취소 이후 재고 복원 방식 검토",
                "## 후속 조치\nQA 점검 예정",
                "## 결정 사항\n검수 범위 확정\n## 후속 조치\n현장 시연용 바코드 20장 준비")),
            new Scenario(2,m,"거래처 연동 승인 보류",List.of(
                "## 안건\n거래처 연동",
                "## 주요 논의 내용\n승인 일정 미확정",
                "## 논의 내용\n거래처 코드 매핑 방식 검토",
                "## 주요 논의 내용\n수신처 코드 중복 3건 확인",
                "## 후속 조치\n샘플 전문 재전송 예정",
                "## 논의 내용\n운영 전환 보류")),
            new Scenario(3,p,"입고 조회와 인증서 발급",List.of(
                "## 진행 현황\n입고 조회 60%",
                "## 이슈\n인증서 발급 대기",
                "## 주요 수행 실적\n바코드 스캔 이력 조회 화면 개발 완료",
                "## 이슈\n창고별 입고 단위 불일치 2건",
                "## 향후 계획\n재연동 예정",
                "## 진행 현황\n현장 단말기 3대 연결 확인",
                "## 주요 수행 실적\n입고 취소 API 개발 완료",
                "## 향후 계획\n현장 검수 체크리스트 배포 예정")),
            new Scenario(4,p,"권한 개편과 중복 실적",List.of(
                "## 주요 수행 실적\n권한 설계 완료",
                "## 이슈\n외부 사용자 접근 승인 대기",
                "## 주요 수행 실적\n권한 설계 완료",
                "## 주요 수행 실적\n부서 코드 매핑 14건 완료",
                "## 향후 계획\n부서별 접근 권한 테스트 예정",
                "## 이슈\n겸직자 예외 규칙 미확정",
                "## 진행 현황\n권한 회수 배치 개발 80%",
                "## 주요 수행 실적\n감사 이력 조회 화면 개발 완료",
                "## 향후 계획\n협력사 계정 만료 검증 예정",
                "## 향후 계획\n부서 이동 시 권한 회수 테스트 예정")),
            new Scenario(5,w,"검수 공수와 차주 계획",List.of(
                "## 금주 실적\n검수 집계 30%",
                "## 이슈\nQA 담당자 차주 필요 공수 7MD, 가용 공수 5MD",
                "## 금주 실적\n출고 회귀 테스트 시나리오 12건 작성 완료",
                "## 차주 계획\n재배분 검토 예정",
                "## 금주 실적\n재고 오차 4건 재현 완료",
                "## 이슈\n단말기 추가 대여 승인 대기",
                "## 금주 실적\n검수용 데이터 초기화 완료",
                "## 차주 계획\n야간 출고 회귀 테스트 예정")),
            new Scenario(6,w,"출고 API 상충 수치",List.of(
                "## 금주 실적\n출고 API 70%",
                "## 이슈\n진척 산정 기준 확인 요청",
                "## 금주 실적\n출고 API 85%",
                "## 금주 실적\n송장 발행 테스트 15건 통과",
                "## 차주 계획\n진척 기준 합의 예정",
                "## 이슈\n반품 접수 처리 보류",
                "## 차주 계획\n출고 취소 재검증 예정",
                "## 금주 실적\n중복 송장 발행 차단 완료",
                "## 이슈\n택배사 테스트 키 발급 대기",
                "## 금주 실적\n창고 코드 검증 완료")),
            new Scenario(7,w,"교육과 운영 인수인계",List.of(
                "## 금주 실적\n창고 현장 신규 작업자가 입고 단말기의 화면 구성과 바코드 스캔 순서를 익힐 수 있도록 실제 업무 흐름을 바탕으로 예시 화면과 설명 문장을 한 문서로 구성하고 교육 장소에 비치할 인쇄본과 공유용 전자 문서를 함께 마련하여 이번 주에 창고 현장 교육을 위해 미리 준비해 둔 창고 교육 자료 배포 완료",
                "## 금주 실적\n문서 정리 완료",
                "## 차주 계획\n현업 검증 예정",
                "## 금주 실적\n장애 대응 매뉴얼 개정 완료",
                "## 금주 실적\n입고 교육 2회 진행",
                "## 이슈\n교육장 단말기 1대 교체 필요",
                "## 금주 실적\n신규 작업자 계정 12개 발급 완료",
                "## 차주 계획\n현장 문의 취합 예정",
                "## 이슈\n야간조 추가 교육 일정 미확정",
                "## 금주 실적\n교육 동영상 자막 검수 완료",
                "## 차주 계획\n인수인계 회의 예정",
                "## 금주 실적\n창고별 운영 연락망 배포 완료"))
        );
    }
    @Autowired org.springframework.jdbc.core.JdbcTemplate fixtureDb;
    @Autowired org.wonik.coreviaai_be.domain.project.repository.ProjectActionPermissionRepository fixturePermissions;
    record Batch(long project,List<Selection> selections){}
    record Selection(Scenario scenario,LocalDate week,List<Long> ids,String input,PeriodRisk risk){}
    private void dateNote(long id,LocalDate date){
        var t=java.sql.Timestamp.from(date.atTime(9,0).atZone(ReportNotes.SEOUL).toInstant());
        assertEquals(1,fixtureDb.update("update notes set created_at=?,updated_at=? where id=?",t,t,id));
    }
    private long shared(NoteService service,long user,long project,long folder,String title,String body,NoteTag tag){
        return service.createProjectNoteIdempotent(new org.wonik.global.audit.AuditActor(user,"127.0.0.1"),
            user,project,UUID.randomUUID(),folder,title,body,tag).id();
    }
    static List<Scenario> bulkScenarios(){
        var seeds=scenarios();
        return List.of(5,3,2).stream().map(i->{
            var c=seeds.get(i-1);
            return new Scenario(c.number(),c.kind(),c.title()+" 대량 검증",BulkReportCases.bodies(c.kind(),c.bodies()));
        }).toList();
    }
    Batch prepareCases(NoteService service) throws Exception {
        return prepareCases(service,scenarios());
    }
    Batch prepareCases(NoteService service,List<Scenario> cases) throws Exception {
        clock.setInstant(java.time.Instant.now());
        LocalDate today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        var monday=today.with(java.time.DayOfWeek.MONDAY).minusWeeks(2);
        var cfg=new LinkedHashMap<>(validCreateBody("NRPT003"));
        cfg.put("startDate",today.minusDays(28).toString());
        cfg.put("endDate",today.plusDays(60).toString());
        cfg.put("features",List.of("WBS","KANBAN","DELIVERABLE","NOTE"));
        long project=createProject(cfg);
        // Only the new test project. Both teammates can create and share their own notes.
        for(var actor:List.of(ProjectActor.DEVELOPER,ProjectActor.BUSINESS_OWNER)){
            var permission=fixturePermissions.findByProjectIdAndActorAndAction(project,actor,ProjectAction.NOTE_EDIT)
                .orElseGet(()->ProjectActionPermission.of(project,actor,ProjectAction.NOTE_EDIT,ProjectPermissionScope.OWN));
            if(permission.getScope()==ProjectPermissionScope.NONE)permission.changeScope(ProjectPermissionScope.OWN);
            fixturePermissions.saveAndFlush(permission);
        }
        long task=fixtureTask(project,today);
        snapshot(project,today.minusDays(22),task,19,1439,true);
        snapshot(project,monday.plusDays(1),task,5,1439,true);
        snapshot(project,monday.plusDays(4),task,3,1439,true);
        snapshot(project,today.minusDays(1),task,4,1420,false);
        snapshot(project,today,task,2,1439,true);
        long me=creator.getId(),dev=developer.getId(),ops=businessOwner.getId();
        long folder=service.listProjectFolders(me,project).get(0).getId();
        var selections=new ArrayList<Selection>();
        for(var c:cases){
            var kind=c.kind();
            var tag=ReportNotes.tag(kind);
            boolean weekly=kind==ReportEvidence.Kind.WEEKLY;
            LocalDate week=weekly?monday:null;
            LocalDate first=weekly?monday:today.minusDays(c.number()==4?6:3);
            int span=weekly?5:(int)java.time.temporal.ChronoUnit.DAYS.between(first,today);
            var ids=new ArrayList<Long>();
            var input=new StringBuilder("# "+c.title()+"\n");
            for(int i=0;i<c.bodies().size();i++){
                var date=first.plusDays((long)i*span/(c.bodies().size()-1));
                String title=c.title()+" "+(i+1),content=c.bodies().get(i);
                long owner=i<2?me:i%2==0?dev:ops;
                long id=i<2?service.createNote(me,null,title,content,Set.of(tag)).getId()
                    :shared(service,owner,project,folder,title,content,tag);
                dateNote(id,date);
                ids.add(id);
                input.append("\n### 자료 ").append(i+1).append(" · ").append(i<2?"나만 보기":owner==dev?"개발 팀원":"현업 팀원")
                    .append(" · ").append(date).append("\n").append(content).append("\n");
            }
            long other=service.createNote(dev,null,"비공개","제외표식A 타인 개인 노트",Set.of(tag)).getId();
            long wrong=shared(service,dev,project,folder,"다른 태그","제외표식B 업무일지",NoteTag.WORKLOG);
            long omit=shared(service,ops,project,folder,"선택 안 함","제외표식C 미선택 공유 노트",tag);
            for(long id:List.of(other,wrong,omit))dateNote(id,first);
            var own=reportInputs.list(me,project,kind,week,true,null);
            var team=reportInputs.list(me,project,kind,week,false,null);
            assertTrue(own.stream().noneMatch(n->n.id()==other));
            assertTrue(team.stream().noneMatch(n->n.id()==wrong||n.id()==other));
            assertTrue(team.stream().anyMatch(n->n.id()==omit));
            assertTrue(own.stream().filter(n->!n.selectedByDefault()).map(ReportNotes.Item::id).toList().containsAll(ids.subList(0,2)));
            assertTrue(team.stream().filter(n->n.selectedByDefault()&&(n.authorId()==dev||n.authorId()==ops))
                .map(ReportNotes.Item::id).toList().containsAll(ids.subList(2,ids.size())));
            assertThrows(CustomException.class,()->reportInputs.load(dev,project,kind,week,List.of(ids.get(0))));
            for(long bad:List.of(other,wrong))
                assertThrows(CustomException.class,()->reportInputs.load(me,project,kind,week,List.of(ids.get(0),bad)));
            if(weekly){
                long out=shared(service,dev,project,folder,"다른 주","제외표식D 전주 범위 밖",tag);
                dateNote(out,first.minusDays(1));
                assertThrows(CustomException.class,()->reportInputs.load(me,project,kind,week,List.of(out)));
            }
            var loaded=reportInputs.load(me,project,kind,week,ids);
            assertEquals(ids,loaded.notes().stream().map(ReportEvidence.Source::id).toList());
            assertEquals(2L,loaded.notes().stream().filter(ReportEvidence.Source::personal).count());
            assertEquals(first,loaded.period().start());
            assertEquals(weekly?first.plusDays(6):today,loaded.period().end());
            assertFalse(loaded.notes().stream().anyMatch(n->n.body().contains("제외표식")));
            var risk=reportInputs.risk(me,project,kind,loaded.period());
            if(kind==ReportEvidence.Kind.MEETING)assertNull(risk);
            else{
                assertNotNull(risk);
                assertTrue(risk.days().size()>=2);
                assertEquals(weekly?3:2,risk.days().get(risk.days().size()-1).slip());
                assertFalse(risk.detail().contains("19일"));
                input.append("\n").append(risk.detail());
            }
            selections.add(new Selection(c,week,List.copyOf(ids),input.toString(),risk));
        }
        assertEquals(cases.stream().mapToInt(c->c.bodies().size()).sum(),selections.stream().mapToInt(s->s.ids().size()).sum());
        return new Batch(project,List.copyOf(selections));
    }
}
