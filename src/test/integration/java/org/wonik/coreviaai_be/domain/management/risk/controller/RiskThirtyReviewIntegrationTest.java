package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskSnapshotWriter;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.MilestoneTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsDependency;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsItemSource;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsDependencyRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest(properties = "app.ai.risk-response.enabled=${R30_LIVE:false}")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskThirtyReviewIntegrationTest extends ProjectApiTestSupport {

    private static final Instant NOW = Instant.parse("2026-12-10T03:00:00Z");
    private static final LocalDate BASE = LocalDate.of(2026, 12, 9);
    private static final boolean LIVE = Boolean.parseBoolean(System.getenv("R30_LIVE"));
    private static final Path OUTPUT = Path.of("build", "reports",
            LIVE ? "risk-thirty-v5-live" : "risk-thirty-v5-offline");

    @Autowired private WbsTaskRepository tasks;
    @Autowired private WbsDependencyRepository dependencies;
    @Autowired private MilestoneRepository milestones;
    @Autowired private MilestoneTaskRepository milestoneTasks;
    @Autowired private RiskInputLoader inputLoader;
    @Autowired private RiskSnapshotRepository snapshots;
    @Autowired private RiskSnapshotWriter snapshotWriter;

    private record Fixture(long projectId, List<Long> taskIds, Cookie pm, String label) {}
    private final java.util.Map<Long, java.util.Set<String>> expectedLinks = new java.util.HashMap<>();
    private record Job(String name, long owner, int start, int end, String md, int progress) {}

    private Fixture normalFixture(String code, String visibility) throws Exception {
        long project = create(code, "구매 발주 시스템 개선", visibility, false);
        var jobs = List.of(
                new Job("요건 확인", developer.getId(), 10, 11, "1", 0),
                new Job("발주 화면 설계", businessOwner.getId(), 14, 15, "1", 0),
                new Job("API 구현", developer.getId(), 16, 17, "1", 0),
                new Job("최종 검수", businessOwner.getId(), 18, 18, "1", 0));
        Fixture f = fixture(project, jobs, "normal");
        link(f, 0, 1); link(f, 1, 2); link(f, 2, 3);
        milestone(f, "설계 완료", 15, 1);
        milestone(f, "최종 검수", 18, 3);
        return f;
    }

    private long create(String code, String name, String visibility, boolean extraMember) throws Exception {
        var request = validCreateBody(code);
        request.put("name", name);
        request.put("endDate", "2026-12-18");
        request.put("visibility", visibility);
        if (extraMember) {
            request.put("members", List.of(member(developer.getId(), "DEVELOPER"),
                    member(outsider.getId(), "DEVELOPER"),
                    member(businessOwner.getId(), "BUSINESS_OWNER")));
        }
        return createProject(request);
    }

    private Fixture fixture(long project, List<Job> jobs, String label) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < jobs.size(); i++) {
            Job j = jobs.get(i);
            WbsTask t = WbsTask.task(project, i,
                    new TaskDetails(j.name(), null, Set.of(j.owner()),
                            day(j.start()), day(j.end()), new BigDecimal(j.md())),
                    WbsItemSource.MANUAL, creator.getId());
            if (j.progress() != 0) t.changeProgress(j.progress());
            ids.add(tasks.saveAndFlush(t).getId());
        }
        return new Fixture(project, List.copyOf(ids), loginAs(creator), label);
    }

    private void link(Fixture f, int from, int to) {
        expectedLinks.computeIfAbsent(f.projectId(), id -> new java.util.HashSet<>()).add(f.taskIds().get(from) + ">" + f.taskIds().get(to));
        dependencies.saveAndFlush(WbsDependency.finishToStart(f.projectId(),
                f.taskIds().get(from), f.taskIds().get(to), creator.getId()));
    }

    private void milestone(Fixture f, String name, int target, int task) {
        var m = milestones.saveAndFlush(Milestone.of(f.projectId(), name,
                day(target), WbsItemSource.MANUAL, creator.getId()));
        milestoneTasks.saveAndFlush(MilestoneTask.of(m.getId(), f.taskIds().get(task)));
    }

    private void approve(Fixture f) throws Exception {
        readResponse(postJson(projectPath(f) + "/risk-baseline", f.pm(), body("expectedVersion", 0)));
        readResponse(getAs(f.pm(), projectPath(f) + "/risk-baseline"));
    }

    private JsonNode analyze(Fixture f, String start, String end) throws Exception {
        return readResponse(postJson(projectPath(f) + "/risk-analyses", f.pm(),
                body("startDate", start, "endDate", end)));
    }

    private void exportPdf(Fixture f, long id, Cookie user, boolean llm) throws Exception {
        byte[] bytes = getAs(user, projectPath(f) + "/risk-report?snapshotId=" + id)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        Files.createDirectories(OUTPUT);
        Files.write(OUTPUT.resolve(f.label() + "-report.pdf"), bytes);
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isPositive();
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("AI 리스크 분석 보고서", "1. 일정 지연 감지",
                    "2. 업무 과부하 감지", "3. 일정 영향도 분석", "1. 종합 분석 의견",
                    "3. 후속 조치");
            if (llm) assertThat(text).contains("AI 분석 의견 (LLM)")
                    .doesNotContainPattern("(?:TASK|PERSON|OPTION|COMBO)_[A-Z]+");
            else assertThat(text).doesNotContain("AI 분석 의견 (LLM)");
            assertThat(text).contains("계획 마감일", "예상 종료일", "핵심 위험 지표", "0 안전 / 1~29 주의 / 30~100 위험");
            assertThat(text).doesNotContain("W01 필요", "W02 가용", "보고서 해석 기준");
            Files.writeString(OUTPUT.resolve(f.label() + "-report-text.txt"), text);
            assertThat(text).contains("가상 결과 · 실제 변경은 PM 결정 후 반영");
            assertThat(text).doesNotContain("잔존 위험", "BUSINESS_OWNER");
            // Single analysis history is displayed on the overview.
            if (text.contains("분석 1회")) assertThat(text).doesNotContain("위험 점수 추이 상세");
            var lastPage = new PDFTextStripper();
            lastPage.setStartPage(pdf.getNumberOfPages());
            lastPage.setEndPage(pdf.getNumberOfPages());
            String last = lastPage.getText(pdf);
            var pages = jsonMapper.createArrayNode();
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                var pageText = new PDFTextStripper();
                pageText.setStartPage(page);
                pageText.setEndPage(page);
                String extracted = pageText.getText(pdf);
                var row = pages.addObject();
                row.put("page", page);
                row.put("characters", extracted.length());
                row.put("followUpHeading", extracted.contains("3. 후속 조치"));
                row.put("oldNotice", extracted.contains("예상 결과 및 저장 시나리오: 가상 조건 기준")
                        || extracted.contains("최종 업무 배정 및 일정 변경은 프로젝트 관리자가"));
            }
            exportJson(f.label() + "-pdf-pages", pages);
            // A long follow-up section may continue beyond its heading page.
            assertThat(last).isNotBlank();
            assertThat(text.lastIndexOf("1. 종합 분석 의견"))
                    .isGreaterThan(text.indexOf("1. 종합 분석 의견"));
            assertThat(text.lastIndexOf("3. 후속 조치"))
                    .isGreaterThan(text.lastIndexOf("1. 종합 분석 의견"));
            assertThat(last).doesNotContain("예상 결과 및 저장 시나리오: 가상 조건 기준");
            var renderer = new org.apache.pdfbox.rendering.PDFRenderer(pdf);
            for (int page = 0; page < pdf.getNumberOfPages(); page++) {
                var image = renderer.renderImageWithDPI(page, 72);
                assertThat(image.getWidth()).isPositive();
                assertThat(image.getHeight()).isPositive();
            }
        }
    }

    private static void exportJson(String name, JsonNode node) throws Exception {
        Files.createDirectories(OUTPUT);
        Files.writeString(OUTPUT.resolve(name + ".json"), node.toString());
    }

    private static LocalDate day(int n) { return LocalDate.of(2026, 12, n); }
    private static long snapshotId(JsonNode a) { return a.get("snapshotId").asLong(); }
    private static String projectPath(Fixture f) { return PROJECTS + "/" + f.projectId(); }
    private static String analysisPath(Fixture f, long id) { return projectPath(f) + "/risk-analyses/" + id; }

    private void review(Fixture f) throws Exception {
        var calls = new java.util.ArrayList<org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator.CallMetric>();
        try (var observation = org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator.observeCalls(calls::add)) {
            reviewMeasured(f);
        } finally {
            Files.createDirectories(OUTPUT);
            Files.writeString(OUTPUT.resolve(f.label() + "-call-metrics.json"), jsonMapper.writeValueAsString(calls));
        }
    }

    private void reviewMeasured(Fixture f) throws Exception {
        approve(f);
        var a=analyze(f,"2026-12-10","2026-12-16");
        long id=snapshotId(a);
        String b=analysisPath(f,id), k=f.label()+"-";
        exportJson(k+"analysis",a);
        Files.writeString(OUTPUT.resolve(k+"ids.json"), f.taskIds().toString());
        var ranked=readResponse(getAs(f.pm(),b+"/recommendations"));
        RiskRecommendationChecks.verify(ranked);
        exportJson(k+"recommendations",ranked);
        var diagnostics = ranked.get("decisionSupport").get("diagnostics");
        var graph = ranked.get("decisionSupport").get("dependencyLinks");
        assertThat(graph.isArray()).isTrue();
        var actualLinks = graph.valueStream().map(link ->
                link.get("predecessorId").asLong() + ">" + link.get("successorId").asLong())
                .collect(java.util.stream.Collectors.toSet());
        assertThat(actualLinks).isEqualTo(expectedLinks.getOrDefault(f.projectId(), java.util.Set.of()));
        assertThat(graph.size()).isEqualTo(expectedLinks.getOrDefault(f.projectId(), java.util.Set.of()).size());
        var byTaskId = a.get("result").get("tasks").valueStream()
                .collect(java.util.stream.Collectors.toMap(t -> t.get("taskId").asLong(), t -> t));
        for (var edge : graph.valueStream().toList()) {
            var pred = byTaskId.get(edge.get("predecessorId").asLong());
            var succ = byTaskId.get(edge.get("successorId").asLong());
            assertThat(edge.get("predecessorExpectedDelayWorkdays").asInt()).isEqualTo(pred.get("i03").asInt());
            assertThat(edge.get("successorExpectedDelayWorkdays").asInt()).isEqualTo(succ.get("i03").asInt());
            assertThat(edge.get("successorInboundDelayWorkdays").asInt()).isEqualTo(succ.get("i05").asInt());
            assertThat(edge.get("successorOwnAdditionalDelayWorkdays").asInt()).isEqualTo(succ.get("i14").asInt());
        }
        var reasonCount = diagnostics.get("invalidReasons").valueStream().mapToInt(JsonNode::asInt).sum();
        assertThat(reasonCount).isEqualTo(diagnostics.get("invalidCount").asInt());
        assertThat(diagnostics.get("evaluatedCount").asInt()).isEqualTo(
                diagnostics.get("invalidCount").asInt() + diagnostics.get("noImprovementCount").asInt()
                + diagnostics.get("laterEndCount").asInt() + diagnostics.get("overloadTransferCount").asInt()
                + diagnostics.get("acceptedCount").asInt());
        for (var group : ranked.get("decisionSupport").get("taskGroups").valueStream().toList()) {
            for (var alternative : group.get("alternatives").valueStream().toList()) {
                assertThat(alternative.get("currentMembersConfirmed").asBoolean()).isTrue();
            }
        }
        var dates=List.of(body("type","TASK_DATES","taskId",f.taskIds().get(0),"endDate","2026-12-14"));
        var sim=readResponse(postJson(b+"/simulations",f.pm(),body("changes",dates)));
        exportJson(k+"dates",sim);
        var saved=readResponse(postJson(b+"/scenarios",f.pm(),body("requestId",newRequestId(),"name","첫 업무 마감 조정","changes",dates)));
        var detail=readResponse(getAs(f.pm(),b+"/scenarios/"+saved.get("scenarioId").asLong()));
        exportJson(k+"saved",detail);
        assertThat(detail.get("simulation")).isEqualTo(sim);
        int n=0;
        for(var item:ranked.get("recommendations").valueStream().toList()){
            var candidate=item.get("assessment").get("candidate");
            var replay=readResponse(postJson(b+"/simulations",f.pm(),body("changes",candidate.get("changes"))));
            exportJson(k+"replay"+(++n),replay);
            var assessment = item.get("assessment");
            var supportTotal = candidate.get("changes").valueStream()
                    .filter(c -> "SUPPORT".equals(c.get("type").asText()))
                    .map(c -> c.get("estimatedMd").decimalValue()).reduce(BigDecimal.ZERO, BigDecimal::add);
            var alternative = ranked.get("decisionSupport").get("taskGroups").valueStream()
                    .flatMap(g -> g.get("alternatives").valueStream())
                    .filter(alt -> alt.get("candidateId").asText().equals(candidate.get("candidateId").asText()))
                    .findFirst().orElseThrow();
            var personnelTotal = alternative.get("personnel").valueStream()
                    .filter(person -> "SUPPORT".equals(person.get("changeType").asText()))
                    .map(person -> person.get("supportMd").decimalValue()).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(personnelTotal).isEqualByComparingTo(supportTotal);
            assertThat(replay.get("after").get("riskScore").asInt()).isEqualTo(assessment.get("displayAfterScore").asInt());
            assertThat(replay.get("riskReduction").decimalValue()).isEqualByComparingTo(assessment.get("riskReduction").decimalValue());
            assertThat(replay.get("after").get("projectExpectedEnd").asText()).isEqualTo(assessment.get("afterExpectedEnd").asText());
            if(n==1){
                var alt=readResponse(postJson(b+"/scenarios",f.pm(),body("requestId",newRequestId(),"name","최상위 추천","changes",candidate.get("changes"))));
                exportJson(k+"compare",readResponse(postJson(b+"/scenarios/compare",f.pm(),body("scenarioIds",List.of(saved.get("scenarioId").asLong(),alt.get("scenarioId").asLong())))));
            }
        }
        int pair = 0;
        for (var option : ranked.get("decisionSupport").get("combinationSearch").get("options").valueStream().toList()) {
            String suffix = "combined" + (++pair);
            var replay = readResponse(postJson(b+"/simulations", f.pm(), body("changes", option.get("changes"))));
            exportJson(k+suffix+"-replay", replay);
            assertThat(replay.get("after").get("riskScore").asInt()).isEqualTo(option.get("afterScore").asInt());
            assertThat(replay.get("riskReduction").decimalValue()).isEqualByComparingTo(option.get("exactRiskReduction").decimalValue());
            assertThat(replay.get("after").get("projectExpectedEnd").asText()).isEqualTo(option.get("expectedEnd").asText());
            var savedPair = readResponse(postJson(b+"/scenarios", f.pm(), body("requestId",newRequestId(),
                    "name","복합 대응안 "+pair,"changes",option.get("changes"))));
            long pairId = savedPair.get("scenarioId").asLong();
            var detailPair = readResponse(getAs(f.pm(), b+"/scenarios/"+pairId));
            exportJson(k+suffix+"-saved", detailPair);
            assertThat(detailPair.get("simulation")).isEqualTo(replay);
            var comparison = readResponse(postJson(b+"/scenarios/compare",f.pm(),
                    body("scenarioIds",List.of(saved.get("scenarioId").asLong(),pairId))));
            exportJson(k+suffix+"-compare",comparison);
        }
        boolean risk = a.get("result").get("riskScore").asInt() > 0;
        String prioritySource = "NOT_REQUIRED";
        String explanationSource = "NOT_REQUIRED";
        if (risk) {
            var priority = readResponse(postJson(projectPath(f)+"/risk-response?snapshotId="+id,f.pm(),Map.of()));
            exportJson(k+"priority", priority);
            prioritySource = priority.get("source").asText();
        }
        if (n > 0) {
            var explanations = readResponse(postJson(b+"/recommendations/explanations",f.pm(),Map.of()));
            exportJson(k+"explanations", explanations);
            RiskRecommendationChecks.verifyExplanations(ranked, explanations);
            explanationSource = explanations.get("source").asText();
        }
        var advisory = readResponse(postJson(b+"/recommendations/advisory",f.pm(),Map.of()));
        exportJson(k+"advisory", advisory);
        assertThat(advisory.get("snapshotId").asLong()).isEqualTo(id);
        if (a.get("result").get("riskScore").asInt()>0) {
            assertThat(advisory.get("status").asText()).isEqualTo("READY");
            var choice = advisory.get("advice").get("preferredOption").asText();
            var refs = advisory.get("optionRefs").valueStream().toList();
            assertThat(refs.size()).isEqualTo(ranked.get("recommendations").size()
                    + ranked.get("decisionSupport").get("combinationSearch").get("options").size());
            assertThat(choice.equals("NONE") || refs.stream().anyMatch(ref -> ref.get("alias").asText().equals(choice))).isTrue();
            if (refs.isEmpty()) assertThat(choice).isEqualTo("NONE");
            assertThat(advisory.get("candidateDiagnostics")).isEqualTo(diagnostics);
            var mappedTasks = advisory.get("taskRefs").valueStream().map(JsonNode::asLong)
                    .collect(java.util.stream.Collectors.toSet());
            for (var edge : graph.valueStream().toList()) {
                assertThat(mappedTasks).contains(edge.get("predecessorId").asLong(), edge.get("successorId").asLong());
            }
            String expectedAvailability = !refs.isEmpty() ? "OPTIONS_AVAILABLE"
                    : diagnostics.get("availableHelperCount").asInt() == 0 ? "NO_AVAILABLE_HELPER"
                    : diagnostics.get("eligibleTaskCount").asInt() == 0 ? "NO_ELIGIBLE_TASK"
                    : diagnostics.get("evaluatedCount").asInt() == 0 ? "NO_EVALUATED_OPTION" : "NO_VERIFIED_OPTION";
            assertThat(advisory.get("candidateAvailability").asText()).isEqualTo(expectedAvailability);

            for (String field : List.of("rootCause","alternativeTradeoffs","decisionBasis","priorityReason","preconditions","pmNextSteps")) {
                assertThat(advisory.get("advice").get(field).asText()).isNotBlank();
            }
        } else {
            assertThat(advisory.get("status").asText()).isEqualTo("NOT_REQUIRED");
        }
        // Report is exported after the advisory API to verify the same authorized cache entry is reused.
        String advisorySource = advisory.get("source").asText();
        var evidence = jsonMapper.createObjectNode();
        evidence.put("liveRequested", LIVE);
        evidence.put("configuredModel", System.getenv("AI_LLM_MODEL"));
        evidence.put("priorityRequired", risk);
        evidence.put("prioritySource", prioritySource);
        evidence.put("explanationRequired", n > 0);
        evidence.put("explanationSource", explanationSource);
        evidence.put("advisoryRequired", risk);
        evidence.put("advisorySource", advisorySource);
        exportJson(k+"llm-evidence", evidence);
        exportPdf(f,id,f.pm(),"LLM".equals(advisorySource));
        // Never count a silent fallback as a successful live test. Preserve artifacts before asserting.
        if (LIVE) {
            assertThat(prioritySource).as("priority source for %s", f.label())
                    .isEqualTo(risk ? "LLM" : "NOT_REQUIRED");
            assertThat(explanationSource).as("explanation source for %s", f.label())
                    .isEqualTo(n > 0 ? "LLM" : "NOT_REQUIRED");
            assertThat(advisorySource).as("advisory source for %s", f.label())
                    .isEqualTo(risk ? "LLM" : "NOT_REQUIRED");
        }

    }
    @Test void P01() throws Exception {
        clock.setInstant(NOW);
        var f=normalFixture("R30-P01","COMPANY");
        review(new Fixture(f.projectId(), f.taskIds(), f.pm(), "P01"));
    }
    @Test void P02() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P02","전자 결재","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P02");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P03() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P03","출입 게이트","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P03");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P04() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P04","품질 문서 이관","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),7,8,"1",50),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P04");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P05() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P05","계약 원본 보존","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),7,8,"1",90),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P05");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P06() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P06","감사 증빙","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),7,8,"6",10),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P06");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P07() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P07","재고 동기화","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",40),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P07");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P08() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P08","사내 업무포털 고도화","DEPARTMENT",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"3",0),
            new Job("F 문서 작성",creator.getId(),7,8,"2",50),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"4",25)),"P08");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P09() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P09","배차 최적화","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"6",10),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P09");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P10() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P10","생산 실적 집계","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"6",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P10");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P11() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P11","모바일 검수","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"6",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P11");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P12() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P12","발주 승인","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"7",10)),"P12");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P13() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P13","창고 피킹","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"3",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P13");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        approve(normalFixture("X-P13","COMPANY"));
        review(f);
    }
    @Test void P14() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P14","협력사 포털","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"2",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P14");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        approve(normalFixture("X-P14","COMPANY"));
        review(f);
    }
    @Test void P15() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P15","원가 배부","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"4",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P15");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        approve(normalFixture("X-P15","COMPANY"));
        review(f);
    }
    @Test void P16() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P16","설비 알람","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"6",30),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P16");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P17() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P17","검사 장비 연동","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"3",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P17");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P18() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P18","라벨 인쇄","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"4",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P18");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P19() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P19","출하 검증","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"2",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P19");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P20() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P20","설계 승인","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",40),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P20");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"A API 개발 완료",11,0);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P21() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P21","정산 마감","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"2",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P21");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P22() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P22","생산 설비 모니터링 고도화","MEMBERS_ONLY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"3",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"3",0),
            new Job("F 문서 작성",creator.getId(),7,8,"2",50),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"8",0)),"P22");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P23() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P23","물류 관제","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"6",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"4",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"2",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"4",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"5",50)),"P23");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P24() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P24","고객 보상","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"4",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),7,8,"3",50),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"9",0)),"P24");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P25() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P25","보안 로그","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"6",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"6",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"4",0),
            new Job("F 문서 작성",creator.getId(),10,16,"6",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"9",0)),"P25");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P26() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P26","공정 추적","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"6",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"3",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P26");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P27() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P27","재해 복구","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"6",20),
            new Job("B 화면 연동",outsider.getId(),14,15,"6",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"2",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"2",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"5",0),
            new Job("F 문서 작성",creator.getId(),10,16,"7",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"9",0)),"P27");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P28() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P28","정밀 계측","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"5",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P28");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P29() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P29","정밀 계측 추가 변경","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"5",60),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"5.1",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P29");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
    @Test void P30() throws Exception {
        clock.setInstant(NOW);
        long id=create("R30-P30","부품 추적","COMPANY",true);
        var f=fixture(id,List.of(
            new Job("A API 개발",developer.getId(),7,11,"3",40),
            new Job("B 화면 연동",outsider.getId(),14,15,"2",0),
            new Job("C 통합 테스트",outsider.getId(),17,17,"1",0),
            new Job("D 최종 검증",outsider.getId(),18,18,"1",0),
            new Job("E 별도 기능 개발",developer.getId(),14,18,"2",0),
            new Job("F 문서 작성",creator.getId(),10,16,"1",0),
            new Job("G 화면 개선",businessOwner.getId(),7,16,"3",50)),"P30");
        link(f,0,1);link(f,1,2);link(f,2,3);
        milestone(f,"C 통합 테스트 완료",17,2);
        milestone(f,"D 최종 검증 완료",18,3);
        review(f);
    }
}
