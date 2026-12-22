package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskSnapshotWriter;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.common.exception.ErrorCode;

@SpringBootTest(properties = "app.ai.risk-response.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskAutomaticRecommendationApiIntegrationTest extends ProjectApiTestSupport {

    @Autowired
    private RiskInputLoader inputLoader;
    @Autowired
    private RiskSnapshotWriter snapshotWriter;
    @Autowired
    private RiskSnapshotRepository snapshots;

    @Test
    void officialAnalysisSupportsRecommendationsSimulationsAndScenariosWithoutManualAnalysis() throws Exception {
        var now = Instant.parse("2026-12-10T03:00:00Z");
        var base = LocalDate.of(2026, 12, 9);
        clock.setInstant(now);
        var createBody = validCreateBody("RISK-AUTO-RECOMMEND");
        createBody.put("members", List.of(member(developer.getId(), "DEVELOPER"),
                member(outsider.getId(), "DEVELOPER")));
        long projectId = createProject(createBody);
        Cookie pm = loginAs(creator);
        Cookie viewer = loginAs(developer);
        String root = PROJECTS + "/" + projectId;
        readResponse(postJson(root + "/wbs/tasks", pm, body(
                "requestId", newRequestId(), "parentTaskId", null, "name", "API 개발",
                "assigneeUserId", developer.getId(), "startDate", "2026-12-10",
                "endDate", "2026-12-11", "estimatedHours", 32)));
        readResponse(postJson(root + "/wbs/tasks", pm, body(
                "requestId", newRequestId(), "parentTaskId", null, "name", "지원 인력 업무",
                "assigneeUserId", outsider.getId(), "startDate", "2026-12-17",
                "endDate", "2026-12-18", "estimatedHours", 8)));
        readResponse(postJson(root + "/risk-baseline", pm, body("expectedVersion", 0)));

        var input = inputLoader.load(projectId, base).orElseThrow();
        var result = RiskEngine.compute(input);
        long taskId = input.projectTasks().stream()
                .filter(t -> t.assigneeIds().contains(developer.getId())).findFirst().orElseThrow().id();

        // 기존 결과 전용 스냅샷은 임의 복원하지 않는다.
        long legacy = snapshotWriter.save(result, RiskRecalcWorker.RULE_VERSION, now.minusSeconds(1));
        var oldScore = readResponse(getAs(pm, root + "/risk-score"));
        assertThat(oldScore.get("simulationAvailable").asBoolean()).isFalse();
        expectError(getAs(viewer, root + "/risk-analyses/" + legacy + "/recommendations"),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);

        // 워커와 동일한 자동 저장 경로. H2 테스트에서 PostgreSQL 큐 SQL을 직접 실행하지 않는다.
        long id = snapshotWriter.saveAutomatic(input, result, RiskRecalcWorker.RULE_VERSION, now);
        var stored = snapshots.findById(id).orElseThrow();
        assertThat(stored.isManualAnalysis()).isFalse();
        assertThat(stored.getAnalysisRequestedBy()).isNull();
        assertThat(stored.getAnalysisInput()).isNotBlank();
        assertThat(stored.getAnalysisStartDate()).isEqualTo(input.analysisPeriod().startDate());
        assertThat(stored.getAnalysisEndDate()).isEqualTo(input.analysisPeriod().endDate());
        assertThat(snapshots.findManualAnalysisHistory(projectId, PageRequest.of(0, 20))).isEmpty();
        assertThat(snapshots.findById(legacy).orElseThrow().getAnalysisInput()).isNull();
        var score = readResponse(getAs(viewer, root + "/risk-score"));
        assertThat(score.get("snapshotId").asLong()).isEqualTo(id);
        assertThat(score.get("simulationAvailable").asBoolean()).isTrue();
        assertThat(score.get("riskScore").isNull()).isFalse();
        assertThat(score.get("analysisInput")).isNull();

        long count = snapshots.count();
        String storedInput = stored.getAnalysisInput();
        String path = root + "/risk-analyses/" + id;
        var rec = readResponse(getAs(viewer, path + "/recommendations"));
        assertThat(rec.get("snapshotId").asLong()).isEqualTo(id);
        assertThat(rec.get("riskScore").asInt()).isEqualTo(score.get("riskScore").asInt());
        assertThat(rec.get("startDate").asString()).isEqualTo(input.analysisPeriod().startDate().toString());
        assertThat(rec.get("endDate").asString()).isEqualTo(input.analysisPeriod().endDate().toString());
        assertThat(rec.get("analysisInput")).isNull();
        assertThat(readResponse(getAs(viewer, path + "/scenarios")).get("items").size()).isZero();

        var changes = List.of(body("type", "ESTIMATED_MD", "taskId", taskId, "estimatedHours", 16));
        var sim = readResponse(postJson(path + "/simulations", viewer, body("changes", changes)));
        assertThat(sim.get("snapshotId").asLong()).isEqualTo(id);
        assertThat(sim.get("before").get("riskScore").asInt()).isEqualTo(score.get("riskScore").asInt());
        assertThat(sim.get("analysisInput")).isNull();

        expectError(postJson(path + "/scenarios", viewer, body("requestId", newRequestId(),
                "name", "권한 없는 저장", "changes", changes)), ErrorCode.PROJECT_PM_ONLY);
        var saved = readResponse(postJson(path + "/scenarios", pm, body("requestId", newRequestId(),
                "name", "자동 기준 대응안", "changes", changes)));
        assertThat(saved.get("baseSnapshotId").asLong()).isEqualTo(id);
        assertThat(readResponse(getAs(viewer, path + "/scenarios")).get("items").size()).isEqualTo(1);
        assertThat(readResponse(getAs(viewer, path + "/scenarios/" + saved.get("scenarioId").asLong()))
                .get("baseSnapshotId").asLong()).isEqualTo(id);

        // PM 전용 수동 분석 상세에 자동 분석이 섞이지 않는다.
        expectError(getAs(pm, path), ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
        Cookie executive = loginAs(itExecutive);
        expectError(getAs(executive, path + "/recommendations"), ErrorCode.PROJECT_ACTION_FORBIDDEN);
        long other = createProject(validCreateBody("RISK-AUTO-OTHER"));
        expectError(getAs(pm, PROJECTS + "/" + other + "/risk-analyses/" + id + "/recommendations"),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);

        assertThat(snapshots.count()).isEqualTo(count);
        assertThat(snapshots.findLatestForProject(projectId).orElseThrow().getId()).isEqualTo(id);
        assertThat(snapshots.findById(id).orElseThrow().getAnalysisInput()).isEqualTo(storedInput);
        assertThat(inputLoader.load(projectId, base).orElseThrow().projectTasks())
                .containsExactlyInAnyOrderElementsOf(input.projectTasks());
    }
}
