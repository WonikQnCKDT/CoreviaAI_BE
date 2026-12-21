package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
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
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskSimulationApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final Instant NOW =
            Instant.parse("2026-12-09T03:00:00Z");

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Autowired
    private RiskSnapshotRepository snapshots;

    @Autowired
    private RiskInputLoader inputLoader;

    private long projectId;
    private long snapshotId;
    private long taskId;
    private long helperId;

    private Cookie pm;

    @BeforeEach
    void setup() throws Exception {

        clock.setInstant(NOW);

        // 기존 개발자 외에 지원 가능한 개발자를 추가한다.
        var createBody =
                validCreateBody("RISK-SIMULATION-1");

        createBody.put(
                "members",
                List.of(
                        member(developer.getId(), "DEVELOPER"),
                        member(businessOwner.getId(), "BUSINESS_OWNER"),
                        member(outsider.getId(), "DEVELOPER")));

        projectId =
                createProject(createBody);

        pm = loginAs(creator);

        helperId = outsider.getId();

        // 분석 대상 업무: 2영업일 동안 4MD 필요
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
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

        // 지원 인력의 기존 업무.
        // 분석 기간과 겹치지 않도록 배정한다.
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/wbs/tasks",
                        pm,
                        body(
                                "requestId", newRequestId(),
                                "parentTaskId", null,
                                "name", "지원 인력 기존 업무",
                                "assigneeUserId", helperId,
                                "startDate", "2026-12-17",
                                "endDate", "2026-12-18",
                                "estimatedHours", 8)));

        // 기준 계획 승인
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-baseline",
                        pm,
                        body("expectedVersion", 0)));

        // 수동 리스크 분석 실행
        JsonNode analysis =
                readResponse(
                        postJson(
                                PROJECTS + "/" + projectId
                                        + "/risk-analyses",
                                pm,
                                body(
                                        "startDate", "2026-12-10",
                                        "endDate", "2026-12-11")));

        snapshotId =
                analysis.get("snapshotId").asLong();

        // 목록 순서에 의존하지 않고 대상 업무를 찾는다.
        taskId =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks()
                        .stream()
                        .filter(task ->
                                task.assigneeIds()
                                        .contains(developer.getId()))
                        .findFirst()
                        .orElseThrow()
                        .id();
    }

    @Test
    void comparesRiskWithoutChangingActualProjectData()
            throws Exception {

        long snapshotCount = snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        JsonNode result =
                simulate(
                        projectId,
                        snapshotId,
                        pm,
                        taskId,
                        2.0);

        assertThat(result.get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(
                result.get("riskReduction")
                        .decimalValue())
                .isPositive();

        assertThat(
                result.get("before")
                        .get("riskScore")
                        .asInt())
                .isGreaterThan(
                        result.get("after")
                                .get("riskScore")
                                .asInt());

        assertThat(
                result.get("before")
                        .get("overloadedCount")
                        .asInt())
                .isEqualTo(1);

        assertThat(
                result.get("after")
                        .get("overloadedCount")
                        .asInt())
                .isZero();

        assertOriginalDataUnchanged(
                snapshotCount,
                storedInput);

        // 원본 분석 입력을 API로 노출하지 않는다.
        assertThat(result.get("analysisInput"))
                .isNull();

        assertThat(result.get("changedInput"))
                .isNull();
    }

    @Test
    void supportAllocationReducesRiskWithoutChangingActualTasks()
            throws Exception {

        long snapshotCount = snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalProjectTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        JsonNode result =
                readResponse(
                        postJson(
                                simulationPath(
                                        projectId,
                                        snapshotId),
                                pm,
                                supportBody(helperId, 2.0)));

        JsonNode before = result.get("before");
        JsonNode after = result.get("after");

        JsonNode beforeTask =
                findTask(before.get("tasks"), taskId);

        JsonNode afterTask =
                findTask(after.get("tasks"), taskId);

        // 위험 점수 감소
        assertThat(result.get("riskReduction").decimalValue())
                .isPositive();

        assertThat(before.get("riskScore").asInt())
                .isGreaterThan(after.get("riskScore").asInt());

        // D07: 잔여 예상 공수는 변경하지 않는다.
        assertThat(
                beforeTask.get("delay")
                        .get("d07").decimalValue())
                .isEqualByComparingTo("4");

        assertThat(
                afterTask.get("delay")
                        .get("d07").decimalValue())
                .isEqualByComparingTo("4");

        // D08: 지원 투입으로 잔여 가용 공수가 증가한다.
        assertThat(
                beforeTask.get("delay")
                        .get("d08").decimalValue())
                .isEqualByComparingTo("2");

        assertThat(
                afterTask.get("delay")
                        .get("d08").decimalValue())
                .isEqualByComparingTo("4");

        // D09: 공수 부족량이 해소된다.
        assertThat(
                beforeTask.get("delay")
                        .get("d09").decimalValue())
                .isEqualByComparingTo("2");

        assertThat(
                afterTask.get("delay")
                        .get("d09").decimalValue())
                .isZero();

        // 일정 지연 위험 해소
        assertThat(beforeTask.get("delayJudgment").asString())
                .isEqualTo("DELAY_RISK");

        assertThat(afterTask.get("delayJudgment").asString())
                .isNotEqualTo("DELAY_RISK");

        // I02: 해당 업무 예상 완료일 단축
        assertThat(
                beforeTask.get("impact")
                        .get("i02").asString())
                .isEqualTo("2026-12-15");

        assertThat(
                afterTask.get("impact")
                        .get("i02").asString())
                .isEqualTo("2026-12-11");

        // 업무 과부하 인원 감소
        assertThat(before.get("overloadedCount").asInt())
                .isEqualTo(1);

        assertThat(after.get("overloadedCount").asInt())
                .isZero();

        // W01: 기존 담당자와 지원 담당자의 공수 분담
        JsonNode primary =
                findPerson(
                        after.get("persons"),
                        developer.getId());

        JsonNode supporter =
                findPerson(
                        after.get("persons"),
                        helperId);

        assertThat(primary.get("w01").decimalValue())
                .isEqualByComparingTo("2");

        assertThat(supporter.get("w01").decimalValue())
                .isEqualByComparingTo("2");

        // 지원은 전체 업무량을 임의로 줄이는 기능이 아니다.
        assertThat(
                primary.get("w01").decimalValue()
                        .add(supporter.get("w01").decimalValue()))
                .isEqualByComparingTo("4");

        // 실제 WBS와 원본 분석 결과는 그대로 유지한다.
        assertOriginalDataUnchanged(
                snapshotCount,
                storedInput);

        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalProjectTasks);

        assertThat(result.get("analysisInput"))
                .isNull();

        assertThat(result.get("changedInput"))
                .isNull();
    }

    @Test
    void rejectsPrimaryAssigneeAsSupporter()
            throws Exception {

        expectError(
                postJson(
                        simulationPath(projectId, snapshotId),
                        pm,
                        supportBody(developer.getId(), 2.0)),

                ErrorCode.INVALID_RISK_SIMULATION);
    }

    @Test
    void rejectsSupporterOutsideAnalysisInput()
            throws Exception {

        expectError(
                postJson(
                        simulationPath(projectId, snapshotId),
                        pm,
                        supportBody(Long.MAX_VALUE, 2.0)),

                ErrorCode.INVALID_RISK_SIMULATION);
    }

    /**
     * 프로젝트 조회 권한을 가진 일반 구성원도
     * 예상 공수 변경 시뮬레이션을 실행할 수 있다.
     */
    @Test
    void allowsNonPmSimulation()
            throws Exception {

        Cookie member =
                loginAs(developer);

        long snapshotCount =
                snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        JsonNode pmResult =
                simulate(
                        projectId,
                        snapshotId,
                        pm,
                        taskId,
                        2.0);

        JsonNode memberResult =
                simulate(
                        projectId,
                        snapshotId,
                        member,
                        taskId,
                        2.0);

        // 동일한 분석 및 변경 조건이라면
        // 사용자 역할에 관계없이 같은 결과를 반환한다.
        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("snapshotId")
                        .asLong())
                .isEqualTo(snapshotId);

        assertThat(
                memberResult.get("riskReduction")
                        .decimalValue())
                .isPositive();

        assertThat(
                memberResult.get("before")
                        .get("riskScore")
                        .asInt())

                .isGreaterThan(
                        memberResult.get("after")
                                .get("riskScore")
                                .asInt());

        // 실제 업무 정보 및 원본 분석 데이터 유지
        assertOriginalDataUnchanged(
                snapshotCount,
                storedInput);

        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);

        assertThat(memberResult.get("analysisInput"))
                .isNull();

        assertThat(memberResult.get("changedInput"))
                .isNull();
    }

    /**
     * 일반 구성원도 지원 인력 투입에 따른
     * 위험 감소 효과를 확인할 수 있다.
     */
    @Test
    void allowsNonPmSupportSimulation()
            throws Exception {

        Cookie member =
                loginAs(developer);

        long snapshotCount =
                snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        var originalTasks =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks();

        JsonNode pmResult =
                readResponse(
                        postJson(
                                simulationPath(
                                        projectId,
                                        snapshotId),

                                pm,

                                supportBody(helperId, 2.0)));

        JsonNode memberResult =
                readResponse(
                        postJson(
                                simulationPath(
                                        projectId,
                                        snapshotId),

                                member,

                                supportBody(helperId, 2.0)));

        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("riskReduction")
                        .decimalValue())
                .isPositive();

        JsonNode after =
                memberResult.get("after");

        JsonNode afterTask =
                findTask(after.get("tasks"), taskId);

        // 지원 인력을 투입해도 실제 잔여 필요 공수는 유지된다.
        assertThat(
                afterTask.get("delay")
                        .get("d07")
                        .decimalValue())
                .isEqualByComparingTo("4");

        // 가상 지원 투입으로 가용 공수가 증가한다.
        assertThat(
                afterTask.get("delay")
                        .get("d08")
                        .decimalValue())
                .isEqualByComparingTo("4");

        assertThat(
                afterTask.get("delay")
                        .get("d09")
                        .decimalValue())
                .isZero();

        // 과부하 위험 인원 감소
        assertThat(after.get("overloadedCount").asInt())
                .isZero();

        JsonNode primary =
                findPerson(
                        after.get("persons"),
                        developer.getId());

        JsonNode supporter =
                findPerson(
                        after.get("persons"),
                        helperId);

        assertThat(primary.get("w01").decimalValue())
                .isEqualByComparingTo("2");

        assertThat(supporter.get("w01").decimalValue())
                .isEqualByComparingTo("2");

        // 가상 지원 인력 배정으로 실제 WBS는 변경되지 않는다.
        assertOriginalDataUnchanged(
                snapshotCount,
                storedInput);

        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);

        assertThat(memberResult.get("analysisInput"))
                .isNull();

        assertThat(memberResult.get("changedInput"))
                .isNull();
    }

    @Test
    void rejectsOtherProjectsSnapshot()
            throws Exception {

        long otherProject =
                createProject(
                        validCreateBody("RISK-SIMULATION-2"));

        expectError(
                postJson(
                        simulationPath(
                                otherProject,
                                snapshotId),
                        pm,
                        body(
                                "changes",
                                List.of(
                                        body(
                                                "type", "ESTIMATED_MD",
                                                "taskId", taskId,
                                                "estimatedHours", 16.0)))),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    @Test
    void rejectsInvalidEstimatedEffort()
            throws Exception {
        expectError(postJson(simulationPath(projectId, snapshotId), pm,
                body("changes", List.of(body("type", "ESTIMATED_MD", "taskId", taskId, "estimatedMd", 2.0)))),
                ErrorCode.INVALID_RISK_SIMULATION);

        expectError(
                postJson(
                        simulationPath(projectId, snapshotId),
                        pm,
                        body(
                                "changes",
                                List.of(
                                        body(
                                                "type", "ESTIMATED_MD",
                                                "taskId", taskId,
                                                "estimatedHours", -16.0)))),

                ErrorCode.INVALID_RISK_SIMULATION);

        // 일반 구성원에게도 동일한 입력 검증 기준을 적용한다.
        Cookie member =
                loginAs(developer);

        expectError(
                postJson(
                        simulationPath(projectId, snapshotId),
                        member,
                        body(
                                "changes",
                                List.of(
                                        body(
                                                "type", "ESTIMATED_MD",
                                                "taskId", taskId,
                                                "estimatedHours", -16.0)))),

                ErrorCode.INVALID_RISK_SIMULATION);
    }

    @Test
    void rejectsUnknownTask()
            throws Exception {

        expectError(
                postJson(
                        simulationPath(projectId, snapshotId),
                        pm,
                        body(
                                "changes",
                                List.of(
                                        body(
                                                "type", "ESTIMATED_MD",
                                                "taskId", Long.MAX_VALUE,
                                                "estimatedHours", 16.0)))),

                ErrorCode.INVALID_RISK_SIMULATION);
    }

    private java.util.Map<String, Object> supportBody(
            final long supporterId,
            final double supportMd) {

        return body(
                "changes",
                List.of(
                        body(
                                "type", "SUPPORT",
                                "taskId", taskId,
                                "assigneeIds", List.of(supporterId),
                                "estimatedHours", supportMd * 8,
                                "startDate", "2026-12-10")));
    }

    private void assertOriginalDataUnchanged(
            final long snapshotCount,
            final String storedInput) {

        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(storedInput);

        var currentTask =
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks()
                        .stream()
                        .filter(task ->
                                task.id() == taskId)
                        .findFirst()
                        .orElseThrow();

        assertThat(currentTask.estimatedMd())
                .isEqualByComparingTo("4");

        assertThat(currentTask.assigneeIds())
                .containsExactly(developer.getId());
    }

    private static JsonNode findTask(
            final JsonNode tasks,
            final long taskId) {

        return tasks.valueStream()
                .filter(task ->
                        task.get("taskId").asLong() == taskId)
                .findFirst()
                .orElseThrow();
    }

    private static JsonNode findPerson(
            final JsonNode persons,
            final long personId) {

        return persons.valueStream()
                .filter(person ->
                        person.get("personId").asLong() == personId)
                .findFirst()
                .orElseThrow();
    }

    private JsonNode simulate(
            final long project,
            final long snapshot,
            final Cookie cookie,
            final long task,
            final double effort)
            throws Exception {

        return readResponse(
                postJson(
                        simulationPath(project, snapshot),
                        cookie,
                        body(
                                "changes",
                                List.of(
                                        body(
                                                "type", "ESTIMATED_MD",
                                                "taskId", task,
                                                "estimatedHours", effort * 8)))));
    }

    private static String simulationPath(
            final long project,
            final long snapshot) {

        return PROJECTS
                + "/" + project
                + "/risk-analyses/"
                + snapshot
                + "/simulations";
    }
}