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
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

@SpringBootTest(
        properties = "app.ai.risk-response.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskMitigationRecommendationApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final Instant NOW =
            Instant.parse("2026-12-10T03:00:00Z");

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

        var createBody =
                validCreateBody("RISK-REC-1");

        createBody.put(
                "members",
                List.of(
                        member(
                                developer.getId(),
                                "DEVELOPER"),

                        member(
                                businessOwner.getId(),
                                "BUSINESS_OWNER"),

                        member(
                                outsider.getId(),
                                "DEVELOPER")));

        projectId =
                createProject(createBody);

        pm = loginAs(creator);

        helperId = outsider.getId();

        // 위험 업무
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/wbs/tasks",
                        pm,
                        body(
                                "requestId", newRequestId(),
                                "parentTaskId", null,
                                "name", "API 개발",
                                "assigneeUserId", developer.getId(),
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11",
                                "estimatedEffort", 4.0)));

        // 지원 인력의 기존 업무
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
                                "estimatedEffort", 1.0)));

        // 기준 계획 승인
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-baseline",
                        pm,
                        body("expectedVersion", 0)));

        // 수동 분석 실행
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
                analysis.get("snapshotId")
                        .asLong();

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
    void returnsRankedRecommendations()
            throws Exception {

        JsonNode result =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        assertThat(result.get("projectId").asLong())
                .isEqualTo(projectId);

        assertThat(result.get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(result.get("scoreAvailable").asBoolean())
                .isTrue();

        assertThat(result.get("evaluatedCount").asInt())
                .isPositive();

        assertThat(result.get("riskScore").asInt())
                .isPositive();

        assertThat(result.get("planVersion").asString())
                .isEqualTo("V1");

        JsonNode recommendations =
                result.get("recommendations");

        assertThat(recommendations.size())
                .isPositive();

        JsonNode first =
                recommendations.get(0);

        assertThat(first.get("priority").asInt())
                .isEqualTo(1);

        JsonNode assessment =
                first.get("assessment");

        assertThat(assessment.get("status").asString())
                .isEqualTo("IMPROVED");

        assertThat(assessment.get("riskReduction").decimalValue())
                .isPositive();

        assertThat(assessment.get("beforeScore").decimalValue())
                .isEqualByComparingTo(
                        result.get("exactRiskScore").decimalValue());

        assertThat(assessment.get("afterScore").decimalValue())
                .isLessThan(
                        assessment.get("beforeScore").decimalValue());

        JsonNode change =
                assessment.get("candidate")
                        .get("changes")
                        .get(0);

        assertThat(change.get("type").asString())
                .isEqualTo("SUPPORT");

        assertThat(change.get("taskId").asLong())
                .isEqualTo(taskId);

        assertThat(
                change.get("assigneeIds")
                        .get(0)
                        .asLong())
                .isEqualTo(helperId);

        assertThat(change.get("estimatedMd").decimalValue())
                .isEqualByComparingTo("2");
    }

    @Test
    void matchesExistingSimulationResult()
            throws Exception {

        JsonNode recommendation =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        JsonNode assessment =
                recommendation
                        .get("recommendations")
                        .get(0)
                        .get("assessment");

        JsonNode simulation =
                readResponse(
                        postJson(
                                PROJECTS + "/"
                                        + projectId
                                        + "/risk-analyses/"
                                        + snapshotId
                                        + "/simulations",
                                pm,
                                body(
                                        "changes",
                                        List.of(
                                                body(
                                                        "type", "SUPPORT",
                                                        "taskId", taskId,
                                                        "assigneeIds",
                                                        List.of(helperId),
                                                        "estimatedMd", 2.0,
                                                        "startDate",
                                                        "2026-12-10")))));

        assertThat(
                assessment.get("riskReduction")
                        .decimalValue())

                .isEqualByComparingTo(
                        simulation.get("riskReduction")
                                .decimalValue());

        assertThat(
                assessment.get("displayAfterScore")
                        .asInt())

                .isEqualTo(
                        simulation.get("after")
                                .get("riskScore")
                                .asInt());

        assertThat(
                assessment.get("afterExpectedEnd")
                        .asString())

                .isEqualTo(
                        simulation.get("after")
                                .get("projectExpectedEnd")
                                .asString());
    }

    @Test
    void returnsExplanationWithoutChangingRecommendation()
            throws Exception {

        // 먼저 정량 대응 방안 조회
        JsonNode original =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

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

        // 대응 방안 설명 생성
        JsonNode result =
                readResponse(
                        postJson(
                                explanationPath(
                                        projectId,
                                        snapshotId),
                                pm,
                                Map.of()));

        // 테스트 환경에서는 LLM을 호출하지 않는다.
        assertThat(result.get("source").asString())
                .isEqualTo("RULE_BASED");

        JsonNode analysis =
                result.get("analysis");

        // 설명 생성 전후 정량 분석 결과가 동일하다.
        assertThat(analysis)
                .isEqualTo(original);

        JsonNode recommendations =
                analysis.get("recommendations");

        JsonNode explanations =
                result.get("explanations");

        assertThat(explanations.size())
                .isEqualTo(recommendations.size());

        assertThat(explanations.size())
                .isPositive();

        // 모든 설명이 기존 대응 방안과
        // 동일한 순서 및 후보 ID를 유지한다.
        for (int i = 0;
                i < recommendations.size();
                i++) {

            JsonNode recommendation =
                    recommendations.get(i);

            JsonNode explanation =
                    explanations.get(i);

            assertThat(
                    explanation.get("priority")
                            .asInt())

                    .isEqualTo(
                            recommendation.get("priority")
                                    .asInt());

            assertThat(
                    explanation.get("candidateId")
                            .asString())

                    .isEqualTo(
                            recommendation.get("assessment")
                                    .get("candidate")
                                    .get("candidateId")
                                    .asString());

            assertThat(
                    explanation.get("rationale")
                            .asString())
                    .isNotBlank();

            assertThat(
                    explanation.get("assumption")
                            .asString())
                    .isNotBlank();
        }

        // 설명 생성으로 분석 이력이 추가되지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        // 기존 분석 입력 변경 방지
        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(storedInput);

        // 실제 업무 변경 방지
        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);

        // 내부 분석 원문은 반환하지 않는다.
        assertThat(analysis.get("analysisInput"))
                .isNull();

        assertThat(analysis.get("changedInput"))
                .isNull();
    }

    /**
     * PM이 아닌 프로젝트 구성원도
     * 대응 방안의 설명을 생성할 수 있다.
     */
    @Test
    void allowsNonPmExplanationRequest()
            throws Exception {

        Cookie member =
                loginAs(developer);

        JsonNode original =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        long snapshotCount =
                snapshots.count();

        String storedInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        JsonNode result =
                readResponse(
                        postJson(
                                explanationPath(
                                        projectId,
                                        snapshotId),
                                member,
                                Map.of()));

        assertThat(result.get("source").asString())
                .isEqualTo("RULE_BASED");

        JsonNode analysis =
                result.get("analysis");

        // PM과 동일한 정량 분석 결과 제공
        assertThat(analysis)
                .isEqualTo(original);

        assertThat(analysis.get("projectId").asLong())
                .isEqualTo(projectId);

        assertThat(analysis.get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(result.get("explanations").size())
                .isPositive();

        assertThat(result.get("explanations").size())
                .isEqualTo(
                        analysis.get("recommendations").size());

        // 일반 구성원의 설명 요청도
        // 분석 데이터 및 이력을 변경하지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(storedInput);

        // 내부 분석 원문을 노출하지 않는다.
        assertThat(analysis.get("analysisInput"))
                .isNull();

        assertThat(analysis.get("changedInput"))
                .isNull();
    }

    @Test
    void rejectsOtherProjectsExplanationRequest()
            throws Exception {

        long otherProject =
                createProject(
                        validCreateBody("RISK-REC-2"));

        expectError(
                postJson(
                        explanationPath(
                                otherProject,
                                snapshotId),
                        pm,
                        Map.of()),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    @Test
    void doesNotModifyProjectOrSnapshot()
            throws Exception {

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

        JsonNode result =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())
                .isEqualTo(storedInput);

        assertThat(
                inputLoader.load(projectId, BASE)
                        .orElseThrow()
                        .projectTasks())
                .containsExactlyInAnyOrderElementsOf(
                        originalTasks);

        assertThat(result.get("analysisInput"))
                .isNull();

        assertThat(result.get("changedInput"))
                .isNull();
    }

    /**
     * 개발자도 PM과 동일한
     * 대응 우선순위 및 예상 개선 효과를 조회할 수 있다.
     */
    @Test
    void allowsNonPmRecommendationRequest()
            throws Exception {

        Cookie member =
                loginAs(developer);

        JsonNode pmResult =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        JsonNode memberResult =
                readResponse(
                        getAs(
                                member,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(memberResult.get("projectId").asLong())
                .isEqualTo(projectId);

        assertThat(memberResult.get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(
                memberResult.get("recommendations").size())
                .isPositive();

        assertThat(memberResult.get("analysisInput"))
                .isNull();

        assertThat(memberResult.get("changedInput"))
                .isNull();
    }

    /**
     * 현업 담당자도 프로젝트 대응 방안을
     * PM과 동일하게 확인할 수 있다.
     */
    @Test
    void allowsBusinessOwnerRecommendationRequest()
            throws Exception {

        Cookie member =
                loginAs(businessOwner);

        JsonNode pmResult =
                readResponse(
                        getAs(
                                pm,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        JsonNode memberResult =
                readResponse(
                        getAs(
                                member,
                                recommendationPath(
                                        projectId,
                                        snapshotId)));

        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("recommendations").size())
                .isPositive();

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
                        validCreateBody("RISK-REC-2"));

        expectError(
                getAs(
                        pm,
                        recommendationPath(
                                otherProject,
                                snapshotId)),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    @Test
    void rejectsUnknownSnapshot()
            throws Exception {

        expectError(
                getAs(
                        pm,
                        recommendationPath(
                                projectId,
                                Long.MAX_VALUE)),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    private static String recommendationPath(
            final long project,
            final long snapshot) {

        return PROJECTS
                + "/" + project
                + "/risk-analyses/"
                + snapshot
                + "/recommendations";
    }

    private static String explanationPath(
            final long project,
            final long snapshot) {

        return recommendationPath(
                project,
                snapshot)
                + "/explanations";
    }
}