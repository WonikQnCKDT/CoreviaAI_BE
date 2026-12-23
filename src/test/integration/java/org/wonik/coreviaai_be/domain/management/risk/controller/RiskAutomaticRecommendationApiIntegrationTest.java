package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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
        createBody.put("endDate", "2026-12-18");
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
        clearInvocations(riskRecalcQueue);
        expectError(postJson(root + "/risk-baseline/analyze", viewer, body()), ErrorCode.PROJECT_PM_ONLY);
        var request = readResponse(postJson(root + "/risk-baseline/analyze", pm, body()));
        assertThat(request.get("baselineVersion").asInt()).isEqualTo(1);
        assertThat(request.get("requestedAt").isNull()).isFalse();
        var again = readResponse(postJson(root + "/risk-baseline/analyze", pm, body()));
        assertThat(again.get("baselineVersion").asInt()).isEqualTo(1);
        verify(riskRecalcQueue, times(2)).enqueueInputChanged(projectId);
        assertThat(readResponse(getAs(pm, root + "/risk-baseline")).get("version").asInt()).isEqualTo(1);
        // 접수만으로 분석 완료나 수동 분석 이력이 생성되지 않는다.
        assertThat(readResponse(getAs(pm, root + "/risk-score")).isNull()).isTrue();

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

        var history = readResponse(getAs(viewer, root + "/risk-score/history?size=1"));
        assertThat(history.get("items").get(0).get("analysisVersion").asLong()).isEqualTo(2L);
        assertThat(history.get("items").get(0).get("snapshotId").asLong()).isEqualTo(id);
        var older = readResponse(getAs(viewer, root + "/risk-score/history?size=1&cursor="
                + history.get("nextCursor").asString()));
        assertThat(older.get("items").get(0).get("analysisVersion").asLong()).isEqualTo(1L);
        assertThat(older.get("items").get(0).get("snapshotId").asLong()).isEqualTo(legacy);
        long count = snapshots.count();
        String storedInput = stored.getAnalysisInput();
        String path = root + "/risk-analyses/" + id;
        var rec = readResponse(getAs(viewer, path + "/recommendations"));
        assertThat(rec.get("snapshotId").asLong()).isEqualTo(id);
        assertThat(rec.get("riskScore").asInt()).isEqualTo(score.get("riskScore").asInt());
        assertThat(rec.get("startDate").asString()).isEqualTo(input.analysisPeriod().startDate().toString());
        assertThat(rec.get("endDate").asString()).isEqualTo(input.analysisPeriod().endDate().toString());
        assertThat(rec.get("analysisInput")).isNull();
        assertThat(rec.get("scoreAvailable").asBoolean()).isTrue();
        // FE가 추천에서 받은 changes를 수정하지 않고 가상 시뮬레이션으로 넘기는 계약.
        var recommendations = rec.get("recommendations");
        assertThat(recommendations.size()).isPositive();
        for (int index = 0; index < recommendations.size(); index++) {
            var assessment = recommendations.get(index).get("assessment");
            var selected = readResponse(postJson(path + "/simulations", viewer,
                    body("changes", assessment.get("candidate").get("changes"))));
            assertThat(selected.get("snapshotId").asLong()).isEqualTo(id);
            assertThat(selected.get("before").get("riskScore")).isEqualTo(assessment.get("displayBeforeScore"));
            assertThat(selected.get("after").get("riskScore")).isEqualTo(assessment.get("displayAfterScore"));
            assertThat(selected.get("displayRiskReduction")).isEqualTo(assessment.get("displayRiskReduction"));
            assertThat(selected.get("after").get("projectExpectedEnd")).isEqualTo(assessment.get("afterExpectedEnd"));
            assertThat(selected.get("after").get("projectDelayDays")).isEqualTo(assessment.get("afterDelayDays"));
        }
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

        // 별도의 가상 분석을 저장해도 공식 위험 추이의 회차와 최신 포인터를 바꾸지 않는다.
        snapshotWriter.saveManual(input, creator.getId(), RiskRecalcWorker.RULE_VERSION, now.plusSeconds(1));
        var afterManual = readResponse(getAs(viewer, root + "/risk-score/history?size=10"));
        assertThat(afterManual.get("items").size()).isEqualTo(2);
        assertThat(afterManual.get("items").get(0).get("analysisVersion").asLong()).isEqualTo(2L);
        assertThat(afterManual.get("items").get(0).get("snapshotId").asLong()).isEqualTo(id);
        assertThat(snapshots.findLatestForProject(projectId).orElseThrow().getId()).isEqualTo(id);
    }
    @Test
    void updatingRealWbsAssigneesRecalculatesOfficialSnapshotWithoutLlm() throws Exception {
        var now = Instant.parse("2026-12-10T03:00:00Z");
        var base = LocalDate.of(2026, 12, 9);
        clock.setInstant(now);
        var createBody = validCreateBody("RISK-MULTI-ASSIGNEE");
        createBody.put("endDate", "2026-12-16");
        createBody.put("members", List.of(member(developer.getId(), "DEVELOPER"),
                member(outsider.getId(), "DEVELOPER")));
        long projectId = createProject(createBody);
        Cookie pm = loginAs(creator);
        String root = PROJECTS + "/" + projectId;
        var created = readResponse(postJson(root + "/wbs/tasks", pm, body(
                "requestId", newRequestId(), "parentTaskId", null, "name", "공수 분담 업무",
                "assigneeUserId", developer.getId(), "startDate", "2026-12-10",
                "endDate", "2026-12-16", "estimatedHours", 64)));
        long taskId = created.get("taskId").asLong();
        var node = created.get("tasks").get(0);
        assertThat(node.get("id").asLong()).isEqualTo(taskId);
        readResponse(postJson(root + "/risk-baseline/analyze", pm, body()));
        var original = inputLoader.load(projectId, base).orElseThrow();
        var before = RiskEngine.compute(original);
        long oldId = snapshotWriter.saveAutomatic(original, before, RiskRecalcWorker.RULE_VERSION, now);
        var oldScore = readResponse(getAs(pm, root + "/risk-score?includeTasks=true"));

        clearInvocations(riskRecalcQueue);
        readResponse(patchJson(pm, body("name", "공수 분담 업무", "description", null,
                "assigneeUserIds", List.of(developer.getId(), outsider.getId()),
                "startDate", "2026-12-10", "endDate", "2026-12-16",
                "version", node.get("version").asLong()),
                root + "/wbs/tasks/{taskId}", taskId));
        verify(riskRecalcQueue).enqueueInputChanged(projectId);
        var changed = inputLoader.load(projectId, base).orElseThrow();
        assertThat(changed.projectTasks().get(0).assigneeIds())
                .containsExactlyInAnyOrder(developer.getId(), outsider.getId());
        assertThat(changed.projectTasks().get(0).estimatedMd()).isEqualByComparingTo("8");

        clock.setInstant(now.plusSeconds(1));
        readResponse(postJson(root + "/risk-baseline/analyze", pm, body()));
        var after = RiskEngine.compute(changed);
        long newId = snapshotWriter.saveAutomatic(changed, after, RiskRecalcWorker.RULE_VERSION, now.plusSeconds(1));
        var newScore = readResponse(getAs(pm, root + "/risk-score?includeTasks=true"));

        assertThat(oldScore.get("snapshotId").asLong()).isEqualTo(oldId);
        assertThat(newScore.get("snapshotId").asLong()).isEqualTo(newId);
        assertThat(newScore.get("riskScore").asInt()).isLessThan(oldScore.get("riskScore").asInt());
        assertThat(before.tasks().get(0).delay().d08()).isEqualByComparingTo("5");
        assertThat(after.tasks().get(0).delay().d08()).isEqualByComparingTo("10");
        assertThat(after.tasks().get(0).impact().i01()).isEqualTo(4);
        assertThat(after.persons()).hasSize(2).allSatisfy(p -> {
            assertThat(p.w01()).isEqualByComparingTo("4");
            assertThat(p.w04()).isEqualByComparingTo("80");
        });
        assertThat(readResponse(getAs(pm, root + "/risk-score?includeTasks=true&snapshotId=" + oldId)))
                .isEqualTo(oldScore);
    }

}
