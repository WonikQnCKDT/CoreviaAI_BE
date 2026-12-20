package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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
class RiskScenarioApiIntegrationTest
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
                        validCreateBody("RISK-SCEN-1"));

        pm =
                loginAs(creator);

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
                                "estimatedHours", 32)));

        // 기준 계획 승인
        readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/risk-baseline",

                        pm,

                        body("expectedVersion", 0)));

        // 수동 분석 실행
        JsonNode analysis =
                createAnalysis();

        snapshotId =
                analysis.get("snapshotId")
                        .asLong();

        taskId =
                inputLoader.load(
                                projectId,
                                BASE)
                        .orElseThrow()
                        .projectTasks()
                        .get(0)
                        .id();
    }

    @Test
    void savesAndReadsSimulationResult()
            throws Exception {

        long snapshotCount =
                snapshots.count();

        long scenarioCount =
                scenarios.count();

        String originalInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        JsonNode saved =
                saveScenario(
                        "공수 개선 A안",
                        2.0);

        long scenarioId =
                saved.get("scenarioId")
                        .asLong();

        assertThat(scenarioId)
                .isPositive();

        assertThat(saved.get("baseSnapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(saved.get("name").asString())
                .isEqualTo("공수 개선 A안");

        JsonNode simulation =
                saved.get("simulation");

        assertThat(
                simulation.get("riskReduction")
                        .decimalValue())
                .isPositive();

        assertThat(
                simulation.get("before")
                        .get("riskScore")
                        .asInt())

                .isGreaterThan(
                        simulation.get("after")
                                .get("riskScore")
                                .asInt());

        // 시나리오 상세 재조회
        JsonNode detail =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath()
                                        + "/"
                                        + scenarioId));

        assertThat(detail)
                .isEqualTo(saved);

        assertThat(scenarios.count())
                .isEqualTo(scenarioCount + 1);

        // 시뮬레이션으로 새 분석 스냅샷을
        // 만들지 않았는지 확인
        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(originalInput);

        // 실제 WBS는 그대로 유지된다.
        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);
    }

    @Test
    void listsSavedScenariosInNewestOrder()
            throws Exception {

        JsonNode first =
                saveScenario("A안", 2.0);

        JsonNode second =
                saveScenario("B안", 3.0);

        JsonNode result =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath()
                                        + "?page=0&size=1"));

        assertThat(
                result.get("totalElements")
                        .asLong())
                .isEqualTo(2);

        assertThat(
                result.get("totalPages")
                        .asInt())
                .isEqualTo(2);

        JsonNode items =
                result.get("items");

        assertThat(items.size())
                .isEqualTo(1);

        assertThat(
                items.get(0)
                        .get("scenarioId")
                        .asLong())

                .isEqualTo(
                        second.get("scenarioId")
                                .asLong());

        // 목록 응답에는 전체 시뮬레이션
        // 상세 데이터를 포함하지 않는다.
        assertThat(
                items.get(0)
                        .get("simulation"))
                .isNull();

        JsonNode nextPage =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath()
                                        + "?page=1&size=1"));

        assertThat(
                nextPage.get("items")
                        .get(0)
                        .get("scenarioId")
                        .asLong())

                .isEqualTo(
                        first.get("scenarioId")
                                .asLong());
    }

    @Test
    void returnsSameScenarioForDuplicateRequest()
            throws Exception {

        long beforeCount =
                scenarios.count();

        String requestId =
                newRequestId();

        Map<String, Object> request =
                saveBody(
                        requestId,
                        "중복 저장 방지",
                        2.0);

        JsonNode first =
                readResponse(
                        postJson(
                                scenarioPath(),
                                pm,
                                request));

        JsonNode second =
                readResponse(
                        postJson(
                                scenarioPath(),
                                pm,
                                request));

        assertThat(second)
                .isEqualTo(first);

        assertThat(scenarios.count())
                .isEqualTo(beforeCount + 1);
    }

    @Test
    void rejectsSameRequestIdWithDifferentChanges()
            throws Exception {

        String requestId =
                newRequestId();

        readResponse(
                postJson(
                        scenarioPath(),
                        pm,
                        saveBody(
                                requestId,
                                "A안",
                                2.0)));

        expectError(
                postJson(
                        scenarioPath(),
                        pm,
                        saveBody(
                                requestId,
                                "A안",
                                3.0)),

                ErrorCode.REQUEST_ID_CONFLICT);
    }

    @Test
    void rejectsInvalidSimulationWithoutSavingScenario()
            throws Exception {

        long beforeCount =
                scenarios.count();

        expectError(
                postJson(
                        scenarioPath(),
                        pm,
                        saveBody(
                                newRequestId(),
                                "잘못된 공수",
                                -2.0)),

                ErrorCode.INVALID_RISK_SIMULATION);

        assertThat(scenarios.count())
                .isEqualTo(beforeCount);
    }

    /**
     * 프로젝트 조회 권한이 있는 일반 구성원이라도
     * 공식 개선 시나리오를 저장할 수는 없다.
     */
    @Test
    void rejectsNonPmScenarioSave()
            throws Exception {

        Cookie member =
                loginAs(developer);

        long beforeCount =
                scenarios.count();

        expectError(
                postJson(
                        scenarioPath(),
                        member,
                        saveBody(
                                newRequestId(),
                                "권한 없는 저장",
                                2.0)),

                ErrorCode.PROJECT_PM_ONLY);

        // 권한 없는 저장 요청으로 데이터가 증가하지 않는다.
        assertThat(scenarios.count())
                .isEqualTo(beforeCount);
    }

    /**
     * 프로젝트 구성원은 PM이 저장한
     * 개선 시나리오 목록을 조회할 수 있다.
     */
    @Test
    void allowsNonPmScenarioList()
            throws Exception {

        JsonNode first =
                saveScenario("공유 시나리오 A안", 2.0);

        JsonNode second =
                saveScenario("공유 시나리오 B안", 3.0);

        Cookie member =
                loginAs(developer);

        long scenarioCount =
                scenarios.count();

        long snapshotCount =
                snapshots.count();

        JsonNode pmResult =
                readResponse(
                        getAs(
                                pm,
                                scenarioPath()
                                        + "?page=0&size=10"));

        JsonNode memberResult =
                readResponse(
                        getAs(
                                member,
                                scenarioPath()
                                        + "?page=0&size=10"));

        // PM과 일반 구성원이 동일한 목록을 조회한다.
        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("totalElements")
                        .asLong())
                .isEqualTo(2);

        JsonNode items =
                memberResult.get("items");

        assertThat(items.size())
                .isEqualTo(2);

        // 최신 등록 시나리오부터 조회
        assertThat(
                items.get(0)
                        .get("scenarioId")
                        .asLong())
                .isEqualTo(
                        second.get("scenarioId")
                                .asLong());

        assertThat(
                items.get(1)
                        .get("scenarioId")
                        .asLong())
                .isEqualTo(
                        first.get("scenarioId")
                                .asLong());

        // 목록 응답에는 전체 상세 정보가 포함되지 않는다.
        assertThat(items.get(0).get("simulation"))
                .isNull();

        // 조회 과정에서 데이터가 추가되지 않는다.
        assertThat(scenarios.count())
                .isEqualTo(scenarioCount);

        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);
    }

    /**
     * 프로젝트 구성원은 저장된 시나리오의
     * 상세 내용과 위험 감소 효과를 확인할 수 있다.
     */
    @Test
    void allowsNonPmScenarioDetail()
            throws Exception {

        JsonNode saved =
                saveScenario(
                        "공유 개선 시나리오",
                        2.0);

        long scenarioId =
                saved.get("scenarioId")
                        .asLong();

        Cookie member =
                loginAs(developer);

        long scenarioCount =
                scenarios.count();

        long snapshotCount =
                snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        JsonNode detail =
                readResponse(
                        getAs(
                                member,
                                scenarioPath()
                                        + "/"
                                        + scenarioId));

        // PM이 저장한 결과와 동일한 상세 데이터 제공
        assertThat(detail)
                .isEqualTo(saved);

        assertThat(detail.get("scenarioId").asLong())
                .isEqualTo(scenarioId);

        assertThat(detail.get("baseSnapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(detail.get("name").asString())
                .isEqualTo("공유 개선 시나리오");

        JsonNode simulation =
                detail.get("simulation");

        assertThat(
                simulation.get("riskReduction")
                        .decimalValue())
                .isPositive();

        assertThat(
                simulation.get("before")
                        .get("riskScore")
                        .asInt())

                .isGreaterThan(
                        simulation.get("after")
                                .get("riskScore")
                                .asInt());

        // 조회로 인해 시나리오가 추가되지 않는다.
        assertThat(scenarios.count())
                .isEqualTo(scenarioCount);

        // 조회로 인해 분석 이력이 추가되지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        // 기존 분석 입력도 변경되지 않는다.
        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(storedInput);
    }

    @Test
    void rejectsScenarioFromDifferentSnapshot()
            throws Exception {

        JsonNode saved =
                saveScenario(
                        "첫 번째 분석 시나리오",
                        2.0);

        long scenarioId =
                saved.get("scenarioId")
                        .asLong();

        // 동일 프로젝트에서 별도의 수동 분석을 생성한다.
        JsonNode otherAnalysis =
                createAnalysis();

        long otherSnapshotId =
                otherAnalysis.get("snapshotId")
                        .asLong();

        assertThat(otherSnapshotId)
                .isNotEqualTo(snapshotId);

        expectError(
                getAs(
                        pm,

                        PROJECTS + "/"
                                + projectId
                                + "/risk-analyses/"
                                + otherSnapshotId
                                + "/scenarios/"
                                + scenarioId),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);

        // 일반 구성원도 다른 분석 이력의
        // 시나리오를 잘못된 경로에서 조회할 수 없다.
        Cookie member =
                loginAs(developer);

        expectError(
                getAs(
                        member,

                        PROJECTS + "/"
                                + projectId
                                + "/risk-analyses/"
                                + otherSnapshotId
                                + "/scenarios/"
                                + scenarioId),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);
    }

    @Test
    void rejectsUnknownScenario()
            throws Exception {

        expectError(
                getAs(
                        pm,

                        scenarioPath()
                                + "/"
                                + Long.MAX_VALUE),

                ErrorCode.RISK_SCENARIO_NOT_FOUND);
    }

    @Test
    void rejectsOtherProjectsSnapshot()
            throws Exception {

        long otherProject =
                createProject(
                        validCreateBody("RISK-SCEN-2"));

        expectError(
                getAs(
                        pm,

                        PROJECTS + "/"
                                + otherProject
                                + "/risk-analyses/"
                                + snapshotId
                                + "/scenarios"),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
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

        return readResponse(
                postJson(

                        scenarioPath(),

                        pm,

                        saveBody(
                                newRequestId(),
                                name,
                                effort)));
    }

    private Map<String, Object> saveBody(

            final String requestId,

            final String name,

            final double effort) {

        return body(

                "requestId",
                requestId,

                "name",
                name,

                "changes",
                List.of(
                        body(
                                "type", "ESTIMATED_MD",
                                "taskId", taskId,
                                "estimatedHours", effort * 8)));
    }

    private String scenarioPath() {

        return PROJECTS
                + "/" + projectId
                + "/risk-analyses/"
                + snapshotId
                + "/scenarios";
    }
}