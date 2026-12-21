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

/**
 * Three fixed representative projects plus fractional MD regression. Existing test DB only.
 * WBS fixture preparation uses repositories; risk workflows use HTTP.
 * Real LLM calls are deliberately disabled for repeatable regression checks.
 */
@SpringBootTest(properties = "app.ai.risk-response.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskThreeProjectE2EIntegrationTest extends ProjectApiTestSupport {

    private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");
    private static final LocalDate BASE = LocalDate.of(2026, 12, 9);
    private static final Path OUTPUT = Path.of("build", "reports", "risk-three-projects");

    @Autowired private WbsTaskRepository tasks;
    @Autowired private WbsDependencyRepository dependencies;
    @Autowired private MilestoneRepository milestones;
    @Autowired private MilestoneTaskRepository milestoneTasks;
    @Autowired private RiskInputLoader inputLoader;
    @Autowired private RiskSnapshotRepository snapshots;
    @Autowired private RiskSnapshotWriter snapshotWriter;

    private record Fixture(long projectId, List<Long> taskIds, Cookie pm, String label) {}
    private record Job(String name, long owner, int start, int end, String md, int progress) {}

    @Test
    void fractionalEffortIsPreservedAcrossWbsAnalysisSimulationAndReport() throws Exception {
        clock.setInstant(NOW);
        long project = create("RISK-E2E-MD", "소수 공수 정밀도 검증", "COMPANY", false);
        Cookie pm = loginAs(creator);

        // Real WBS API: submit hours; the backend converts and rounds exactly once.
        readResponse(postJson(PROJECTS + "/" + project + "/wbs/tasks", pm,
                body("requestId", newRequestId(), "parentTaskId", null,
                        "name", "소수 공수 A", "assigneeUserId", developer.getId(),
                        "startDate", "2026-12-07", "endDate", "2026-12-11",
                        "estimatedHours", new BigDecimal("27.311554"))));
        readResponse(postJson(PROJECTS + "/" + project + "/wbs/tasks", pm,
                body("requestId", newRequestId(), "parentTaskId", null,
                        "name", "소수 공수 B", "assigneeUserId", developer.getId(),
                        "startDate", "2026-12-14", "endDate", "2026-12-16",
                        "estimatedHours", new BigDecimal("20.01"))));
        readResponse(postJson(PROJECTS + "/" + project + "/wbs/tasks", pm,
                body("requestId", newRequestId(), "parentTaskId", null,
                        "name", "지원 인력 기존 업무", "assigneeUserId", businessOwner.getId(),
                        "startDate", "2026-12-16", "endDate", "2026-12-18",
                        "estimatedHours", new BigDecimal("3.21"))));

        var input = inputLoader.load(project, BASE).orElseThrow();
        var taskA = input.projectTasks().stream()
                .filter(t -> t.startDate().equals(day(7))).findFirst().orElseThrow();
        var taskB = input.projectTasks().stream()
                .filter(t -> t.startDate().equals(day(14))).findFirst().orElseThrow();
        assertThat(taskA.estimatedMd()).isEqualByComparingTo("3.5");
        assertThat(taskB.estimatedMd()).isEqualByComparingTo("2.6");
        assertThat(input.projectTasks().stream()
                .filter(t -> t.assigneeIds().contains(businessOwner.getId()))
                .findFirst().orElseThrow().estimatedMd()).isEqualByComparingTo("0.5");
        // Set an actual 10% progress to generate a two-decimal remaining effort.
        var stored = tasks.findById(taskA.id()).orElseThrow();
        assertThat(stored.getEstimatedHours()).isEqualByComparingTo("27.311554");
        stored.changeProgress(10);
        tasks.saveAndFlush(stored);

        Fixture f = new Fixture(project, input.projectTasks().stream().map(t -> t.id()).toList(),
                pm, "fractional");
        approve(f);
        JsonNode analysis = analyze(f, "2026-12-10", "2026-12-16");
        long id = snapshotId(analysis);
        assertThat(analysis.get("result").get("riskScore").asInt()).isEqualTo(18);
        JsonNode risk = task(analysis, taskA.id());
        assertDecimal(risk, "d06", "0.35");
        assertDecimal(risk, "d07", "3.15");
        assertDecimal(risk, "d08", "2");
        assertDecimal(risk, "d09", "1.15");
        assertDecimal(risk, "d10", "157.5");

        // 3.15 + 2.60 = 5.75 MD in the selected five workdays.
        JsonNode load = person(analysis, developer.getId());
        assertDecimal(load, "requiredMd", "5.75");
        assertDecimal(load, "availableMd", "5");
        assertDecimal(load, "excessMd", "0.75");
        assertDecimal(load, "loadPct", "115");
        assertThat(load.get("judgment").asString()).isEqualTo("OVERLOAD_RISK");

        // Re-query persisted data: ignore scale differences only where already verified.
        JsonNode reloaded = readResponse(getAs(pm, analysisPath(f, id)));
        assertSameAnalysisResult(analysis.get("result"), reloaded.get("result"));
        assertDecimal(person(reloaded, developer.getId()), "requiredMd", "5.75");

        String base = analysisPath(f, id);
        JsonNode priority = readResponse(postJson(projectPath(f) + "/risk-response?snapshotId=" + id,
                pm, Map.of()));
        JsonNode target = priority.get("recommendations").valueStream()
                .filter(r -> r.get("type").asString().equals("DELAY")
                        && r.get("targetId").asLong() == taskA.id())
                .findFirst().orElseThrow();
        assertThat(target.get("evidence").asString())
                .contains("실제 진척률: 10%", "완료 환산 공수(D06): 0.35MD");

        List<Map<String, Object>> support = List.of(body("type", "SUPPORT",
                "taskId", taskA.id(), "assigneeIds", List.of(businessOwner.getId()),
                "estimatedMd", new BigDecimal("0.75"), "startDate", "2026-12-10"));
        JsonNode sim = readResponse(postJson(base + "/simulations", pm, body("changes", support)));
        assertThat(sim.get("before").get("riskScore").asInt()).isEqualTo(18);
        assertThat(sim.get("after").get("riskScore").asInt()).isEqualTo(7);
        assertDecimal(sim, "riskReduction", "10.5");
        assertThat(sim.get("displayRiskReduction").asInt()).isEqualTo(11);
        JsonNode ranked = readResponse(getAs(pm, base + "/recommendations"));
        assertThat(ranked.get("riskScore").asInt()).isEqualTo(18);
        assertThat(ranked.get("recommendations").size()).isPositive();
        for (var item : ranked.get("recommendations").valueStream().toList()) {
            var assessment = item.get("assessment");
            assertThat(assessment.get("displayBeforeScore").asInt()).isEqualTo(18);
            assertThat(assessment.get("displayRiskReduction").asInt())
                    .isEqualTo(18 - assessment.get("displayAfterScore").asInt());
        }
        JsonNode simTask = sim.get("after").get("tasks").valueStream()
                .filter(t -> t.get("taskId").asLong() == taskA.id()).findFirst().orElseThrow()
                .get("delay");
        assertDecimal(simTask, "d07", "3.15");
        assertDecimal(simTask, "d08", "2.75");
        assertDecimal(simTask, "d09", "0.40");
        JsonNode simPerson = sim.get("after").get("persons").valueStream()
                .filter(t -> t.get("personId").asLong() == developer.getId()).findFirst().orElseThrow();
        assertDecimal(simPerson, "w01", "5.00");
        assertDecimal(simPerson, "w03", "0");
        assertDecimal(simPerson, "w04", "100");
        assertThat(simPerson.get("judgment").asString()).isEqualTo("NORMAL");
        assertThat(sim.get("after").get("overloadedCount").asInt()).isZero();

        // Three decimal digits must be rejected, not silently rounded.
        expectError(postJson(base + "/simulations", pm, body("changes",
                List.of(body("type", "SUPPORT", "taskId", taskA.id(),
                        "assigneeIds", List.of(businessOwner.getId()),
                        "estimatedMd", new BigDecimal("0.755"), "startDate", "2026-12-10")))),
                ErrorCode.INVALID_RISK_SIMULATION);

        JsonNode scenario = readResponse(postJson(base + "/scenarios", pm,
                body("requestId", newRequestId(), "name", "0.75MD 지원", "changes", support)));
        JsonNode scenarioDetail = readResponse(getAs(pm, base + "/scenarios/"
                + scenario.get("scenarioId").asLong()));
        assertDecimal(scenarioDetail.get("simulation").get("changes").get(0), "estimatedMd", "0.75");
        assertThat(scenarioDetail.get("simulation").get("riskReduction").decimalValue())
                .isEqualByComparingTo(sim.get("riskReduction").decimalValue());

        assertThat(scenarioDetail.get("simulation").get("before").get("riskScore").asInt()).isEqualTo(18);
        assertThat(scenarioDetail.get("simulation").get("displayRiskReduction").asInt()).isEqualTo(11);

        // Neither simulation nor saving a scenario changed the real WBS.
        assertThat(inputLoader.load(project, BASE).orElseThrow().projectTasks().stream()
                .filter(t -> t.id() == taskA.id()).findFirst().orElseThrow().estimatedMd())
                .isEqualByComparingTo("3.5");
        assertDecimal(person(readResponse(getAs(pm, base)), developer.getId()), "requiredMd", "5.75");

        exportJson("fractional-analysis", analysis);
        exportJson("fractional-priority", priority);
        RiskRecommendationChecks.verify(ranked);
        exportJson("fractional-recommendations", ranked);
        exportJson("fractional-simulation", sim);
        exportJson("fractional-scenario", scenarioDetail);
        exportPdf(f, id, pm);
        try (var pdf = Loader.loadPDF(Files.readAllBytes(OUTPUT.resolve("fractional-report.pdf")))) {
            String text = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            assertThat(text).contains("소수 공수 A dev01 이름 2026-12-11 10%",
                    "0.75MD 지원", "11점 감소");
            assertThat(text).doesNotContain("17점 ->", "17점 7점");
            assertThat(text).contains("목차", "1. 종합 분석 의견", "3. 후속 조치");
        }
    }

    @Test
    void customWindowEvidenceUsesSelectedSnapshotAndNotFiveDayDefault() throws Exception {
        clock.setInstant(NOW);
        Fixture f = referenceFixture("RISK-E2E-WIN", "COMPANY", true);
        approve(f);
        JsonNode a = analyze(f, "2026-12-10", "2026-12-11");
        long id = snapshotId(a);
        JsonNode response = readResponse(postJson(
                projectPath(f) + "/risk-response?snapshotId=" + id, f.pm(), Map.of()));
        var overload = response.get("recommendations").valueStream()
                .filter(item -> "OVERLOAD".equals(item.get("type").asString()))
                .toList();
        assertThat(overload).isNotEmpty();
        for (JsonNode item : overload) {
            assertThat(item.get("evidence").asString())
                    .contains("2026-12-10 ~ 2026-12-11", "2영업일")
                    .doesNotContain("5영업일");
        }
    }

    @Test
    void everyRankedRecommendationCanBeReplayedAndTiesAreNotLost() throws Exception {
        clock.setInstant(NOW);
        Fixture f = referenceFixture("RISK-E2E-RP", "COMPANY", false);
        approve(f);
        JsonNode a = analyze(f, "2026-12-10", "2026-12-16");
        long id = snapshotId(a);
        String base = analysisPath(f, id);
        var original = inputLoader.load(f.projectId(), BASE).orElseThrow().projectTasks();
        var savedInput = snapshots.findById(id).orElseThrow().getAnalysisInput();
        JsonNode ranked = readResponse(getAs(f.pm(), base + "/recommendations"));
        List<JsonNode> recommendations = ranked.get("recommendations").valueStream().toList();
        assertThat(recommendations).isNotEmpty();
        JsonNode decisions = ranked.get("decisionSupport");
        assertThat(decisions.get("actorSource").asString()).isEqualTo("CURRENT_PROJECT_MEMBERS");
        assertThat(decisions.get("skillVerified").asBoolean()).isFalse();
        var groups = decisions.get("taskGroups").valueStream().toList();
        // A and E are test inputs; additional qualifying tasks are allowed.
        var taskAGroup = groups.stream().filter(group -> group.get("taskIds").valueStream()
                .anyMatch(taskId -> taskId.asLong() == f.taskIds().get(0))).findFirst().orElseThrow();
        var taskEGroup = groups.stream().filter(group -> group.get("taskIds").valueStream()
                .anyMatch(taskId -> taskId.asLong() == f.taskIds().get(4))).findFirst().orElseThrow();
        var taskAEvidence = taskAGroup.get("tasks").valueStream()
                .filter(t -> t.get("taskId").asLong() == f.taskIds().get(0)).findFirst().orElseThrow();
        var alternatives = groups.stream().flatMap(group -> group.get("alternatives").valueStream()).toList();
        assertThat(taskAEvidence.get("shortageMd").decimalValue()).isEqualByComparingTo("2");
        assertThat(taskAEvidence.get("originalAssignees").valueStream()
                .map(person -> person.get("currentActor").asString()).toList()).contains("DEVELOPER");
        var taskAOptions = taskAGroup.get("alternatives").valueStream().toList();
        assertThat(taskAOptions.stream().flatMap(alt -> alt.get("personnel").valueStream())
                .map(person -> person.get("actorMatch").asString()).toList())
                .contains("SAME_ACTOR", "DIFFERENT_ACTOR");
        assertThat(taskAOptions.stream().flatMap(alt -> alt.get("countIncreases").valueStream())
                .map(JsonNode::asString).toList()).contains("PROGRESS_BEHIND_COUNT_INCREASED");
        assertThat(taskEGroup.get("alternatives").valueStream().flatMap(alt -> alt.get("effects").valueStream())
                .map(JsonNode::asString).toList()).contains("HIGHEST_KNOWN_LOAD_REDUCED");
        assertThat(decisions.get("reviewTasks").valueStream().map(t -> t.get("taskId").asLong()).toList())
                .contains(f.taskIds().get(5), f.taskIds().get(6));

        for (JsonNode item : recommendations) {
            JsonNode assessment = item.get("assessment");
            JsonNode changes = assessment.get("candidate").get("changes");
            JsonNode replay = readResponse(postJson(base + "/simulations", f.pm(),
                    body("changes", changes)));
            var detail = alternatives.stream().filter(alt -> alt.get("candidateId").asString()
                    .equals(assessment.get("candidate").get("candidateId").asString()))
                    .findFirst().orElseThrow();
            for (String side : List.of("before", "after")) {
                for (String field : List.of("projectDelayDays", "delayedCount", "delayRiskCount",
                        "progressBehindCount", "overloadedCount", "affectedMilestones", "affectedSuccessors")) {
                    assertThat(detail.get(side).get(field)).isEqualTo(replay.get(side).get(field));
                }
            }
            for (JsonNode personDetail : detail.get("personnel").valueStream().toList()) {
                assertThat(personDetail.get("currentProjectMember").asBoolean()).isTrue();
                long userId = personDetail.get("userId").asLong();
                for (String side : List.of("before", "after")) {
                    var person = replay.get(side).get("persons").valueStream()
                            .filter(p -> p.get("personId").asLong() == userId).findFirst().orElseThrow();
                    assertThat(personDetail.get(side + "Load").get("loadPct"))
                            .isEqualTo(person.get("w04"));
                    assertThat(personDetail.get(side + "Load").get("excessMd"))
                            .isEqualTo(person.get("w03"));
                }
            }
            assertThat(replay.get("before").get("riskScore").asInt())
                    .isEqualTo(assessment.get("displayBeforeScore").asInt());
            assertThat(replay.get("after").get("riskScore").asInt())
                    .isEqualTo(assessment.get("displayAfterScore").asInt());
            assertThat(replay.get("displayRiskReduction").asInt())
                    .isEqualTo(assessment.get("displayRiskReduction").asInt());
            assertThat(replay.get("riskReduction").decimalValue())
                    .isEqualByComparingTo(assessment.get("riskReduction").decimalValue());
            assertThat(replay.get("after").get("projectExpectedEnd").asString())
                    .isEqualTo(assessment.get("afterExpectedEnd").asString());
        }

        verifyCombinationReplay(f, base, ranked);
        JsonNode expl = readResponse(postJson(base + "/recommendations/explanations",
                f.pm(), Map.of()));
        assertThat(expl.get("source").asString()).isEqualTo("RULE_BASED");
        assertThat(expl.get("analysis")).isEqualTo(ranked);
        RiskRecommendationChecks.verifyExplanations(ranked, expl);
        for (int i = 0; i < recommendations.size(); i++) {
            JsonNode assessment = recommendations.get(i).get("assessment");
            String rationale = expl.get("explanations").get(i).get("rationale").asString();
            assertThat(rationale)
                    .contains(assessment.get("displayBeforeScore").asInt() + "점 → "
                            + assessment.get("displayAfterScore").asInt() + "점",
                            "단독 적용 결과", "적용 후 남는 위험");
        }

        JsonNode changes = recommendations.get(0).get("assessment").get("candidate").get("changes");
        JsonNode first = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "동률 A", "changes", changes)));
        JsonNode second = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "동률 B", "changes", changes)));
        long firstId = first.get("scenarioId").asLong();
        long secondId = second.get("scenarioId").asLong();
        JsonNode tie = readResponse(postJson(base + "/scenarios/compare", f.pm(),
                body("scenarioIds", List.of(firstId, secondId))));
        assertThat(tie.get("bestScenarioIds").valueStream()
                .map(JsonNode::asLong).toList()).containsExactlyInAnyOrder(firstId, secondId);

        List<Map<String, Object>> dates = List.of(body("type", "TASK_DATES",
                "taskId", f.taskIds().get(0), "endDate", "2026-12-14"));
        JsonNode noChange = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "효과 없음", "changes", dates)));
        assertThat(noChange.get("simulation").get("riskReduction").decimalValue()).isZero();

        List<Map<String, Object>> increase = List.of(body("type", "ESTIMATED_MD",
                "taskId", f.taskIds().get(0), "estimatedHours", new BigDecimal("160")));
        JsonNode worse = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "공수 증가", "changes", increase)));
        assertThat(worse.get("simulation").get("riskReduction").decimalValue()).isNegative();
        JsonNode nonPositive = readResponse(postJson(base + "/scenarios/compare", f.pm(),
                body("scenarioIds", List.of(noChange.get("scenarioId").asLong(),
                        worse.get("scenarioId").asLong()))));
        assertThat(nonPositive.get("maxRiskReduction").decimalValue()).isZero();
        assertThat(nonPositive.get("bestScenarioIds").size()).isZero();

        // Independent support for A and E affects the same overload constraint.
        // The reference-engine result is 40 → 10, NOT 40 − (30 + 3).
        var supportA = body("type", "SUPPORT", "taskId", f.taskIds().get(0),
                "assigneeIds", List.of(creator.getId()),
                "estimatedMd", BigDecimal.ONE, "startDate", "2026-12-11");
        var supportE = body("type", "SUPPORT", "taskId", f.taskIds().get(4),
                "assigneeIds", List.of(creator.getId()),
                "estimatedMd", BigDecimal.ONE, "startDate", "2026-12-16");
        JsonNode onlyA = readResponse(postJson(base + "/simulations", f.pm(),
                body("changes", List.of(supportA))));
        JsonNode onlyE = readResponse(postJson(base + "/simulations", f.pm(),
                body("changes", List.of(supportE))));
        JsonNode combined = readResponse(postJson(base + "/simulations", f.pm(),
                body("changes", List.of(supportA, supportE))));
        assertThat(onlyA.get("displayRiskReduction").asInt()).isEqualTo(30);
        assertThat(onlyE.get("displayRiskReduction").asInt()).isEqualTo(3);
        assertThat(combined.get("after").get("riskScore").asInt()).isEqualTo(10);
        assertThat(combined.get("displayRiskReduction").asInt()).isEqualTo(30);
        assertThat(combined.get("riskReduction").decimalValue())
                .isLessThan(onlyA.get("riskReduction").decimalValue()
                        .add(onlyE.get("riskReduction").decimalValue()));

        JsonNode combinedSaved = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "A와 E 동시 지원",
                        "changes", List.of(supportA, supportE))));
        assertThat(combinedSaved.get("simulation").get("riskReduction").decimalValue())
                .isEqualByComparingTo(combined.get("riskReduction").decimalValue());

        assertThat(snapshots.findById(id).orElseThrow().getAnalysisInput()).isEqualTo(savedInput);
        assertThat(inputLoader.load(f.projectId(), BASE).orElseThrow().projectTasks())
                .containsExactlyInAnyOrderElementsOf(original);

        exportJson("review-combined-simulation", combined);
        exportJson("review-combined-scenario", combinedSaved);
        exportJson("review-ranked-replay", ranked);
        exportJson("review-explanations", expl);
        exportJson("review-scenario-tie", tie);
        exportJson("review-scenario-nonpositive", nonPositive);
    }

    private static void assertDecimal(JsonNode node, String field, String expected) {
        assertThat(node.get(field).isNumber()).as(field + " must be numeric").isTrue();
        assertThat(node.get(field).decimalValue()).as(field).isEqualByComparingTo(expected);
    }

    @Test
    void automaticAndManualScoreHistoryRemainSeparateAndReportUsesSelectedTime() throws Exception {
        clock.setInstant(NOW);
        Fixture f = normalFixture("RISK-E2E-H", "COMPANY");
        approve(f);
        LocalDate earlier = BASE.minusDays(1);
        long auto1 = snapshotWriter.save(RiskEngine.compute(inputLoader.load(f.projectId(), earlier).orElseThrow()),
                RiskRecalcWorker.RULE_VERSION, NOW.minusSeconds(86400));
        long auto2 = snapshotWriter.save(RiskEngine.compute(inputLoader.load(f.projectId(), BASE).orElseThrow()),
                RiskRecalcWorker.RULE_VERSION, NOW);
        JsonNode manual1 = analyze(f, "2026-12-11", "2026-12-16");
        clock.setInstant(NOW.plusSeconds(86400));
        f = new Fixture(f.projectId(), f.taskIds(), loginAs(creator), f.label());
        JsonNode manual2 = analyze(f, "2026-12-11", "2026-12-16");

        JsonNode automatic = readResponse(getAs(f.pm(), projectPath(f) + "/risk-score/history"));
        assertThat(automatic.get("items").valueStream().map(x -> x.get("snapshotId").asLong()).toList())
                .containsExactly(auto2, auto1);
        JsonNode manual = readResponse(getAs(f.pm(), projectPath(f) + "/risk-analyses"));
        assertThat(manual.get("items").valueStream().map(x -> x.get("snapshotId").asLong()).toList())
                .containsExactly(snapshotId(manual2), snapshotId(manual1));
        exportJson("history-automatic", automatic);
        exportJson("history-manual", manual);

        assertReportHistory(f, auto1, 1, "history-automatic-first");
        assertReportHistory(f, auto2, 2, "history-automatic-second");
        assertReportHistory(f, snapshotId(manual1), 1, "history-manual-first");
        assertReportHistory(f, snapshotId(manual2), 2, "history-manual-second");
    }

    private void assertReportHistory(Fixture f, long id, int expected, String name) throws Exception {
        byte[] bytes = getAs(f.pm(), projectPath(f) + "/risk-report?snapshotId=" + id)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var pdf = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            assertThat(text).contains("분석 " + expected + "회");
        }
        Files.createDirectories(OUTPUT);
        Files.write(OUTPUT.resolve(name + ".pdf"), bytes);
    }

    @Test
    void normalProjectAllRiskWorkflow() throws Exception {
        clock.setInstant(NOW);
        Fixture f = normalFixture("RISK-E2E-N", "COMPANY");
        approve(f);
        JsonNode a = analyze(f, "2026-12-10", "2026-12-16");
        verifyBase(f, a, 0, 0, 0, "2026-12-18");
        assertThat(a.get("result").get("summary").get("normal").asInt()).isEqualTo(4);
        long id = snapshotId(a);
        JsonNode rec = readResponse(getAs(f.pm(), analysisPath(f, id) + "/recommendations"));
        assertThat(rec.get("recommendations").size()).isZero();
        Cookie reader = loginAs(outsider);
        readResponse(getAs(reader, projectPath(f) + "/risk-score?snapshotId=" + id + "&includeTasks=true"));
        exportJson("normal-recommendations", rec);
        exportPdf(f, id, reader);
        exportJson(f.label() + "-analysis", a);
    }

    @Test
    void referenceProjectAllRiskWorkflow() throws Exception {
        clock.setInstant(NOW);
        Fixture f = referenceFixture("RISK-E2E-R", "DEPARTMENT", false);
        approve(f);
        JsonNode a = analyze(f, "2026-12-10", "2026-12-16");
        verifyBase(f, a, 40, 1, 1, "2026-12-21");
        var summary = a.get("result").get("summary");
        assertThat(summary.get("delayOccurred").asInt()).isEqualTo(1);
        assertThat(summary.get("delayRisk").asInt()).isEqualTo(1);
        assertThat(summary.get("progressBehind").asInt()).isEqualTo(1);
        assertThat(summary.get("normal").asInt()).isEqualTo(4);
        checkTask(a, f.taskIds().get(0), "DELAY_RISK", "2", "2026-12-15");
        checkTask(a, f.taskIds().get(5), "DELAY_OCCURRED", "1", "2026-12-10");
        checkTask(a, f.taskIds().get(6), "PROGRESS_BEHIND", "-2", "2026-12-14");
        assertThat(person(a, developer.getId()).get("loadPct").decimalValue())
                .isEqualByComparingTo("116");

        exerciseImprovements(f, a);

        // Cross-project workload: create a normal project sharing the same developer.
        // The extra project adds 1 MD on T1 and 0.5 MD on T3 in the same 5-day window.
        Fixture extra = normalFixture("RISK-E2E-X", "COMPANY");
        approve(extra);
        JsonNode shared = analyze(f, "2026-12-10", "2026-12-16");
        assertThat(person(shared, developer.getId()).get("requiredMd").decimalValue())
                .isEqualByComparingTo("7.3");
        assertThat(person(shared, developer.getId()).get("loadPct").decimalValue())
                .isEqualByComparingTo("146");
        // A prior snapshot remains identical even after cross-project workload is added.
        JsonNode historical = readResponse(getAs(f.pm(), analysisPath(f, snapshotId(a))));
        assertThat(person(historical, developer.getId()).get("loadPct").decimalValue())
                .isEqualByComparingTo("116");
        exportJson("reference-cross-project-analysis", shared);

        Cookie member = loginAs(developer);
        readResponse(getAs(member, projectPath(f) + "/risk-score?snapshotId=" + snapshotId(a)));
        var sameDept = saveUser("risk-dept-viewer", USER_PASSWORD, SystemRole.USER, devTeam.getId());
        readResponse(getAs(loginAs(sameDept), projectPath(f) + "/risk-score?snapshotId=" + snapshotId(a)));
    }

    @Test
    void complexProjectAllRiskWorkflow() throws Exception {
        clock.setInstant(NOW);
        Fixture f = referenceFixture("RISK-E2E-C", "MEMBERS_ONLY", true);
        approve(f);
        JsonNode a = analyze(f, "2026-12-10", "2026-12-16");
        verifyBase(f, a, 60, 2, 2, "2026-12-22");
        assertThat(task(a, f.taskIds().get(0)).get("i14").asInt()).isEqualTo(2);
        assertThat(task(a, f.taskIds().get(1)).get("i14").asInt()).isEqualTo(1);
        assertThat(task(a, f.taskIds().get(6)).get("i14").asInt()).isEqualTo(3);

        exerciseImprovements(f, a);

        // Explicitly create a non-member ordinary user in a different department.
        var denied = saveUser("risk-audit-out", USER_PASSWORD, SystemRole.USER, salesTeam.getId());
        expectError(getAs(loginAs(denied),
                projectPath(f) + "/risk-report?snapshotId=" + snapshotId(a)),
                ErrorCode.PROJECT_NOT_FOUND);
        expectError(postJson(projectPath(f) + "/risk-analyses", loginAs(developer),
                body("startDate", "2026-12-10", "endDate", "2026-12-16")),
                ErrorCode.PROJECT_PM_ONLY);
    }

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

    private Fixture referenceFixture(String code, String visibility, boolean complex) throws Exception {
        long project = create(code, complex ? "생산 설비 모니터링 고도화" : "사내 업무포털 고도화",
                visibility, true);
        var jobs = List.of(
                new Job("A API 개발", developer.getId(), 7, 11, "5", 20),
                new Job("B 화면 연동", outsider.getId(), 14, 15, complex ? "3" : "2", 0),
                new Job("C 통합 테스트", outsider.getId(), 17, 17, "1", 0),
                new Job("D 최종 검증", outsider.getId(), 18, 18, "1", 0),
                new Job("E 별도 기능 개발", developer.getId(), 14, 18, "3", 0),
                new Job("F 문서 작성", creator.getId(), 7, 8, "2", 50),
                new Job("G 화면 개선", businessOwner.getId(), 7, 16, complex ? "8" : "4", complex ? 0 : 25));
        Fixture f = fixture(project, jobs, complex ? "complex" : "reference");
        link(f, 0, 1); link(f, 1, 2); link(f, 2, 3);
        milestone(f, "통합 테스트 완료", 17, 2);
        milestone(f, "최종 검증 완료", 18, 3);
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

    private void verifyBase(Fixture f, JsonNode a, int score, int overload,
                            int projectDelay, String end) throws Exception {
        assertThat(a.get("baseDate").asString()).isEqualTo("2026-12-09");
        assertThat(a.get("workdays").asInt()).isEqualTo(5);
        var result = a.get("result");
        var summary = result.get("summary");
        assertThat(result.get("tasks").size()).isEqualTo(f.taskIds().size());
        assertThat(result.get("riskScore").asInt()).isEqualTo(score);
        var basis = result.get("scoreBasis");
        assertThat(basis.get("delayPoints").decimalValue()
                .add(basis.get("loadPoints").decimalValue())
                .add(basis.get("impactPoints").decimalValue())
                .setScale(30, java.math.RoundingMode.HALF_UP)
                .setScale(0, java.math.RoundingMode.HALF_UP).intValueExact())
                .isEqualTo(score);
        assertThat(summary.get("overloadedCount").asInt()).isEqualTo(overload);
        assertThat(summary.get("projectDelayDays").asInt()).isEqualTo(projectDelay);
        assertThat(summary.get("expectedEnd").asString()).isEqualTo(end);
        long id = snapshotId(a);
        assertThat(snapshots.findById(id).orElseThrow().isManualAnalysis()).isTrue();
        JsonNode detail = readResponse(getAs(f.pm(), analysisPath(f, id)));
        assertSameAnalysisResult(result, detail.get("result"));
        JsonNode history = readResponse(getAs(f.pm(), projectPath(f) + "/risk-analyses"));
        assertThat(history.get("items").valueStream().map(x -> x.get("snapshotId").asLong()).toList()).contains(id);
        exportJson(f.label() + "-overload-preview", readResponse(getAs(f.pm(), projectPath(f) + "/risk-overloads/preview?startDate=2026-12-10&endDate=2026-12-16")));
        exportJson(f.label() + "-my-overloads", readResponse(getAs(loginAs(developer), "/api/me/risk-overloads?startDate=2026-12-10&endDate=2026-12-16")));
        exportJson(f.label() + "-score-history", readResponse(getAs(f.pm(), projectPath(f) + "/risk-score/history")));
        exportJson(f.label() + "-analysis", a);
    }

    /**
     * D08 is serialized as an integer on analysis creation and as a decimal
     * after DB reload (e.g. 2 vs 2.0). Compare its exact numeric value, then
     * compare all remaining fields with the original strict JSON equality.
     */
    private void verifyCombinationReplay(Fixture f, String base, JsonNode ranked) throws Exception {
        JsonNode search = ranked.get("decisionSupport").get("combinationSearch");
        RiskRecommendationChecks.verify(ranked);
        if ("complex".equals(f.label())) {
            assertThat(search.get("options").size()).isPositive();
            // Keep the known attainable score as a regression ceiling; a better option is valid.
            assertThat(search.get("options").valueStream().mapToInt(o -> o.get("afterScore").asInt())
                    .min().orElseThrow()).isLessThanOrEqualTo(11);
        }
        for (JsonNode option : search.get("options").valueStream().toList()) {
            JsonNode changes = option.get("changes");
            assertThat(changes.size()).isGreaterThanOrEqualTo(2);
            var replay = readResponse(postJson(base + "/simulations", f.pm(), body("changes", changes)));
            assertThat(option.get("afterScore").asInt()).isEqualTo(replay.get("after").get("riskScore").asInt());
            assertThat(option.get("exactRiskReduction").decimalValue())
                    .isEqualByComparingTo(replay.get("riskReduction").decimalValue());
            assertThat(option.get("after").get("projectDelayDays").asInt())
                    .isEqualTo(replay.get("after").get("projectDelayDays").asInt());
            assertThat(option.get("after").get("overloadedCount").asInt())
                    .isEqualTo(replay.get("after").get("overloadedCount").asInt());
        }
        exportJson(f.label() + "-combination-search", search);
    }

    private static void assertSameAnalysisResult(JsonNode expected, JsonNode actual) {
        JsonNode expectedCopy = expected.deepCopy();
        JsonNode actualCopy = actual.deepCopy();

        JsonNode expectedTasks = expectedCopy.get("tasks");
        JsonNode actualTasks = actualCopy.get("tasks");
        assertThat(actualTasks.size()).isEqualTo(expectedTasks.size());

        for (int i = 0; i < expectedTasks.size(); i++) {
            ObjectNode expectedTask = (ObjectNode) expectedTasks.get(i);
            ObjectNode actualTask = (ObjectNode) actualTasks.get(i);

            assertThat(actualTask.get("taskId")).isEqualTo(expectedTask.get("taskId"));
            assertThat(expectedTask.get("d08").isNumber()).isTrue();
            assertThat(actualTask.get("d08").isNumber()).isTrue();
            assertThat(actualTask.get("d08").decimalValue())
                    .as("D08 for taskId=%s", expectedTask.get("taskId").asLong())
                    .isEqualByComparingTo(expectedTask.get("d08").decimalValue());

            // Remove only the field already checked exactly above, from copies only.
            expectedTask.remove("d08");
            actualTask.remove("d08");
        }

        assertThat(actualCopy).isEqualTo(expectedCopy);
    }

    private void exerciseImprovements(Fixture f, JsonNode a) throws Exception {
        long id = snapshotId(a);
        String base = analysisPath(f, id);
        var savedInput = snapshots.findById(id).orElseThrow().getAnalysisInput();
        var original = inputLoader.load(f.projectId(), BASE).orElseThrow().projectTasks();
        JsonNode ranked = readResponse(getAs(f.pm(), base + "/recommendations"));
        assertThat(ranked.get("recommendations").size()).isPositive();
        verifyCombinationReplay(f, base, ranked);
        JsonNode explanation = readResponse(postJson(base + "/recommendations/explanations", f.pm(), Map.of()));
        assertThat(explanation.get("source").asString()).isEqualTo("RULE_BASED");
        assertThat(explanation.get("analysis")).isEqualTo(ranked);
        RiskRecommendationChecks.verifyExplanations(ranked, explanation);
        JsonNode oldPriority = readResponse(postJson(projectPath(f) + "/risk-response?snapshotId=" + id, f.pm(), Map.of()));
        exportJson(f.label() + "-priority", oldPriority);
        exportJson(f.label() + "-recommendations", ranked);
        exportJson(f.label() + "-explanations", explanation);

        // Support on 12/11 by the primary owner of F (F is expected to finish on 12/10).
        List<Map<String, Object>> support = List.of(body("type", "SUPPORT",
                "taskId", f.taskIds().get(0), "assigneeIds", List.of(creator.getId()),
                "estimatedMd", 1.0, "startDate", "2026-12-11"));
        List<Map<String, Object>> dates = List.of(body("type", "TASK_DATES",
                "taskId", f.taskIds().get(0), "endDate", "2026-12-14"));
        JsonNode sim = readResponse(postJson(base + "/simulations", f.pm(), body("changes", support)));
        assertThat(sim.get("riskReduction").decimalValue()).isPositive();
        assertThat(sim.get("before").get("riskScore").asInt()).isEqualTo(a.get("result").get("riskScore").asInt());
        JsonNode first = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "지원 인력 1MD", "changes", support)));
        JsonNode second = readResponse(postJson(base + "/scenarios", f.pm(),
                body("requestId", newRequestId(), "name", "업무 일정 조정", "changes", dates)));
        assertThat(first.get("simulation").get("riskReduction").decimalValue())
                .isEqualByComparingTo(sim.get("riskReduction").decimalValue());

        Cookie member = loginAs(developer);
        long firstId = first.get("scenarioId").asLong(), secondId = second.get("scenarioId").asLong();
        assertThat(readResponse(getAs(member, base + "/scenarios/" + firstId))).isEqualTo(first);
        JsonNode list = readResponse(getAs(member, base + "/scenarios"));
        assertThat(list.get("totalElements").asInt()).isEqualTo(2);
        JsonNode comparison = readResponse(postJson(base + "/scenarios/compare", member,
                body("scenarioIds", List.of(firstId, secondId))));
        assertThat(comparison.get("scenarioCount").asInt()).isEqualTo(2);
        assertThat(comparison.get("maxRiskReduction").decimalValue()).isEqualByComparingTo(
                first.get("simulation").get("riskReduction").decimalValue()
                        .max(second.get("simulation").get("riskReduction").decimalValue()));
        assertThat(snapshots.findById(id).orElseThrow().getAnalysisInput()).isEqualTo(savedInput);
        assertThat(inputLoader.load(f.projectId(), BASE).orElseThrow().projectTasks())
                .containsExactlyInAnyOrderElementsOf(original);
        exportJson(f.label() + "-simulation", sim);
        exportJson(f.label() + "-scenario-support", first);
        exportJson(f.label() + "-scenario-dates", second);
        exportJson(f.label() + "-comparison", comparison);
        exportPdf(f, id, member);
    }

    private void exportPdf(Fixture f, long id, Cookie user) throws Exception {
        byte[] bytes = getAs(user, projectPath(f) + "/risk-report?snapshotId=" + id)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isPositive();
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("AI 리스크 분석 보고서");
            if ("complex".equals(f.label()) || "reference".equals(f.label())) {
                assertThat(text).contains("기존 담당자", "추천 인력", "적용 후 남는 위험", "추가 확인 필요 업무");
            }
            if ("complex".equals(f.label())) {
                assertThat(text).contains("복합 대응 방안", "가용 공수 소진");
            }
        }
        Files.createDirectories(OUTPUT);
        Files.write(OUTPUT.resolve(f.label() + "-report.pdf"), bytes);
    }

    private static void exportJson(String name, JsonNode node) throws Exception {
        Files.createDirectories(OUTPUT);
        Files.writeString(OUTPUT.resolve(name + ".json"), node.toString());
    }

    private static JsonNode task(JsonNode a, long id) {
        return a.get("result").get("tasks").valueStream()
                .filter(x -> x.get("taskId").asLong() == id).findFirst().orElseThrow();
    }
    private static JsonNode person(JsonNode a, long id) {
        return a.get("assignees").valueStream()
                .filter(x -> x.get("userId").asLong() == id).findFirst().orElseThrow();
    }
    private static void checkTask(JsonNode a, long id, String judgment, String d09, String end) {
        var t = task(a, id);
        assertThat(t.get("delayJudgment").asString()).isEqualTo(judgment);
        assertThat(t.get("d09").decimalValue()).isEqualByComparingTo(d09);
        assertThat(t.get("i02").asString()).isEqualTo(end);
    }
    private static LocalDate day(int n) { return LocalDate.of(2026, 12, n); }
    private static long snapshotId(JsonNode a) { return a.get("snapshotId").asLong(); }
    private static String projectPath(Fixture f) { return PROJECTS + "/" + f.projectId(); }
    private static String analysisPath(Fixture f, long id) { return projectPath(f) + "/risk-analyses/" + id; }
}
