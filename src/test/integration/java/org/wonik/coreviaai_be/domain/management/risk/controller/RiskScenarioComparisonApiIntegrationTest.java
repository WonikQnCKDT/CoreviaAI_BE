package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskScenarioRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskScenarioComparisonApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final Instant NOW =
            Instant.parse("2026-12-09T03:00:00Z");

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Autowired
    private RiskScenarioRepository scenarios;

    @Autowired
    private RiskSnapshotRepository snapshots;

    @Autowired
    private RiskInputLoader inputLoader;

    private long projectId;
    private long snapshotId;
    private long taskId;

    private Cookie pm;

    @BeforeEach
    void setup() throws Exception {

        clock.setInstant(NOW);

        projectId =
                createProject(
                        validCreateBody("RISK-CMP-1"));

        pm = loginAs(creator);

        // 위험 업무 생성
        readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/wbs/tasks",

                        pm,

                        body(
                                "requestId", newRequestId(),
                                "parentTaskId", null,
                                "name", "API 개발 업무",
                                "assigneeUserId", developer.getId(),
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11",
                                "estimatedEffort", 4.0)));

        // 기준 계획 승인
        readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/risk-baseline",

                        pm,

                        body("expectedVersion", 0)));

        // 수동 분석 실행
        snapshotId =
                createAnalysis()
                        .get("snapshotId")
                        .asLong();

        taskId =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks()
                        .get(0)
                        .id();
    }

    @Test
    void comparesSavedScenarios()
            throws Exception {

        JsonNode first =
                saveScenario("개선 A안", 2.0);

        JsonNode second =
                saveScenario("개선 B안", 3.0);

        long firstId =
                scenarioId(first);

        long secondId =
                scenarioId(second);

        JsonNode result =
                compare(List.of(firstId, secondId));

        assertThat(result.get("projectId").asLong())
                .isEqualTo(projectId);

        assertThat(
                result.get("baseSnapshotId")
                        .asLong())
                .isEqualTo(snapshotId);

        assertThat(
                result.get("scenarioCount")
                        .asInt())
                .isEqualTo(2);

        JsonNode items =
                result.get("scenarios");

        assertThat(items.size())
                .isEqualTo(2);

        // 저장된 결과 및 요청 순서를 유지한다.
        assertThat(items.get(0))
                .isEqualTo(first);

        assertThat(items.get(1))
                .isEqualTo(second);

        assertThat(
                items.get(0)
                        .get("simulation")
                        .get("before"))
                .isEqualTo(
                        items.get(1)
                                .get("simulation")
                                .get("before"));
    }

    @Test
    void returnsBestScenarioUsingExactRiskReduction()
            throws Exception {

        JsonNode first =
                saveScenario("개선 A안", 2.0);

        JsonNode second =
                saveScenario("개선 B안", 3.0);

        BigDecimal firstReduction =
                riskReduction(first);

        BigDecimal secondReduction =
                riskReduction(second);

        BigDecimal expectedMaximum =
                firstReduction.max(secondReduction);

        assertThat(expectedMaximum)
                .isPositive();

        List<Long> expectedBestIds =
                new ArrayList<>();

        if (firstReduction.compareTo(expectedMaximum) == 0) {

            expectedBestIds.add(
                    scenarioId(first));
        }

        if (secondReduction.compareTo(expectedMaximum) == 0) {

            expectedBestIds.add(
                    scenarioId(second));
        }

        JsonNode result =
                compare(
                        List.of(
                                scenarioId(first),
                                scenarioId(second)));

        assertThat(
                result.get("maxRiskReduction")
                        .decimalValue())
                .isEqualByComparingTo(expectedMaximum);

        List<Long> actualBestIds =
                new ArrayList<>();

        for (JsonNode id :
                result.get("bestScenarioIds")) {

            actualBestIds.add(id.asLong());
        }

        assertThat(actualBestIds)
                .containsExactlyElementsOf(
                        expectedBestIds);
    }

    @Test
    void comparisonDoesNotModifyStoredData()
            throws Exception {

        JsonNode first =
                saveScenario("개선 A안", 2.0);

        JsonNode second =
                saveScenario("개선 B안", 3.0);

        long beforeSnapshotCount =
                snapshots.count();

        long beforeScenarioCount =
                scenarios.count();

        String originalInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        compare(
                List.of(
                        scenarioId(first),
                        scenarioId(second)));

        // 새 분석 스냅샷을 생성하지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(beforeSnapshotCount);

        // 새 시나리오를 생성하지 않는다.
        assertThat(scenarios.count())
                .isEqualTo(beforeScenarioCount);

        // 기준 분석 입력 정보가 유지된다.
        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(originalInput);

        // 실제 WBS 업무가 변경되지 않는다.
        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);

        // 저장된 시나리오의 상세 데이터도 유지된다.
        JsonNode firstDetail =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath(snapshotId)
                                        + "/"
                                        + scenarioId(first)));

        JsonNode secondDetail =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath(snapshotId)
                                        + "/"
                                        + scenarioId(second)));

        assertThat(firstDetail)
                .isEqualTo(first);

        assertThat(secondDetail)
                .isEqualTo(second);
    }

    @Test
    void rejectsDuplicateScenarioIds()
            throws Exception {

        JsonNode saved =
                saveScenario("개선 A안", 2.0);

        long id =
                scenarioId(saved);

        expectError(
                postJson(
                        scenarioPath(snapshotId)
                                + "/compare",

                        pm,

                        body(
                                "scenarioIds",
                                List.of(id, id))),

                ErrorCode.RISK_SCENARIO_COMPARE_INVALID);
    }

    @Test
    void rejectsUnknownScenario()
            throws Exception {

        JsonNode saved =
                saveScenario("개선 A안", 2.0);

        expectError(
                postJson(
                        scenarioPath(snapshotId)
                                + "/compare",

                        pm,

                        body(
                                "scenarioIds",
                                List.of(
                                        scenarioId(saved),
                                        Long.MAX_VALUE))),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);
    }

    @Test
    void rejectsScenarioFromDifferentSnapshot()
            throws Exception {

        JsonNode first =
                saveScenario("첫 번째 분석 A안", 2.0);

        long otherSnapshotId =
                createAnalysis()
                        .get("snapshotId")
                        .asLong();

        assertThat(otherSnapshotId)
                .isNotEqualTo(snapshotId);

        JsonNode second =
                saveScenarioForSnapshot(
                        otherSnapshotId,
                        "두 번째 분석 B안",
                        3.0);

        // 서로 다른 기준 분석의 시나오는 비교할 수 없다.
        expectError(
                postJson(
                        scenarioPath(snapshotId)
                                + "/compare",

                        pm,

                        body(
                                "scenarioIds",
                                List.of(
                                        scenarioId(first),
                                        scenarioId(second)))),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);

        // 일반 구성원에게도 동일한 기준을 적용한다.
        Cookie member =
                loginAs(developer);

        expectError(
                postJson(
                        scenarioPath(snapshotId)
                                + "/compare",

                        member,

                        body(
                                "scenarioIds",
                                List.of(
                                        scenarioId(first),
                                        scenarioId(second)))),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);
    }

    @Test
    void rejectsOtherProjectsSnapshot()
            throws Exception {

        JsonNode first =
                saveScenario("개선 A안", 2.0);

        JsonNode second =
                saveScenario("개선 B안", 3.0);

        long otherProjectId =
                createProject(
                        validCreateBody("RISK-CMP-2"));

        expectError(
                postJson(
                        PROJECTS + "/"
                                + otherProjectId
                                + "/risk-analyses/"
                                + snapshotId
                                + "/scenarios/compare",

                        pm,

                        body(
                                "scenarioIds",
                                List.of(
                                        scenarioId(first),
                                        scenarioId(second)))),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    /**
     * 일반 프로젝트 구성원도 저장된 개선 시나리오를
     * 비교하고 예상 위험 감소 효과를 확인할 수 있다.
     */
    @Test
    void allowsNonPmScenarioComparison()
            throws Exception {

        JsonNode first =
                saveScenario("개선 A안", 2.0);

        JsonNode second =
                saveScenario("개선 B안", 3.0);

        Cookie member =
                loginAs(developer);

        long beforeSnapshotCount =
                snapshots.count();

        long beforeScenarioCount =
                scenarios.count();

        String originalInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        List<Long> scenarioIds =
                List.of(
                        scenarioId(first),
                        scenarioId(second));

        JsonNode pmResult =
                compare(scenarioIds);

        JsonNode memberResult =
                readResponse(
                        postJson(
                                scenarioPath(snapshotId)
                                        + "/compare",

                                member,

                                body(
                                        "scenarioIds",
                                        scenarioIds)));

        // PM과 일반 구성원의 비교 결과가 동일하다.
        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("projectId")
                        .asLong())
                .isEqualTo(projectId);

        assertThat(
                memberResult.get("baseSnapshotId")
                        .asLong())
                .isEqualTo(snapshotId);

        assertThat(
                memberResult.get("scenarioCount")
                        .asInt())
                .isEqualTo(2);

        JsonNode items =
                memberResult.get("scenarios");

        assertThat(items.size())
                .isEqualTo(2);

        assertThat(items.get(0))
                .isEqualTo(first);

        assertThat(items.get(1))
                .isEqualTo(second);

        // 예상 위험 감소량이 가장 큰 시나리오를 표시한다.
        BigDecimal expectedMaximum =
                riskReduction(first)
                        .max(riskReduction(second));

        assertThat(
                memberResult.get("maxRiskReduction")
                        .decimalValue())
                .isEqualByComparingTo(expectedMaximum);

        assertThat(
                memberResult.get("bestScenarioIds"))
                .isNotEmpty();

        // 비교 실행은 실제 데이터에 영향을 주지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(beforeSnapshotCount);

        assertThat(scenarios.count())
                .isEqualTo(beforeScenarioCount);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(originalInput);

        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);
    }

    private JsonNode createAnalysis()
            throws Exception {

        return readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/risk-analyses",

                        pm,

                        body(
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11")));
    }

    private JsonNode saveScenario(
            final String name,
            final double effort)
            throws Exception {

        return saveScenarioForSnapshot(
                snapshotId,
                name,
                effort);
    }

    private JsonNode saveScenarioForSnapshot(
            final long baseSnapshotId,
            final String name,
            final double effort)
            throws Exception {

        return readResponse(
                postJson(
                        scenarioPath(baseSnapshotId),

                        pm,

                        body(
                                "requestId",
                                newRequestId(),

                                "name",
                                name,

                                "changes",
                                List.of(
                                        body(
                                                "type",
                                                "ESTIMATED_MD",

                                                "taskId",
                                                taskId,

                                                "estimatedMd",
                                                effort)))));
    }

    private JsonNode compare(
            final List<Long> scenarioIds)
            throws Exception {

        return readResponse(
                postJson(
                        scenarioPath(snapshotId)
                                + "/compare",

                        pm,

                        body(
                                "scenarioIds",
                                scenarioIds)));
    }

    private static long scenarioId(
            final JsonNode scenario) {

        return scenario.get("scenarioId")
                .asLong();
    }

    private static BigDecimal riskReduction(
            final JsonNode scenario) {

        return scenario.get("simulation")
                .get("riskReduction")
                .decimalValue();
    }

    private String scenarioPath(
            final long baseSnapshotId) {

        return PROJECTS
                + "/" + projectId
                + "/risk-analyses/"
                + baseSnapshotId
                + "/scenarios";
    }
}