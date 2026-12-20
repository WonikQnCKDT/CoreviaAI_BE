package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;

import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskManualAnalysisApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final String ANALYSES =
            PROJECTS + "/{projectId}/risk-analyses";

    private static final String DETAIL =
            ANALYSES + "/{snapshotId}";

    private static final String SCORE_HISTORY =
            PROJECTS + "/{projectId}/risk-score/history";

    private static final Instant NOW =
            Instant.parse("2026-12-09T03:00:00Z");

    private static final LocalDate BASE =
            LocalDate.of(2026, 12, 9);

    @Autowired
    private RiskSnapshotRepository snapshots;

    @Autowired
    private ProjectRiskLatestRepository latest;

    private long projectId;

    private Cookie pm;

    @BeforeEach
    void setup() throws Exception {

        clock.setInstant(NOW);

        projectId =
                createProject(
                        validCreateBody("RISK-MANUAL-1"));

        pm = loginAs(creator);

        createTask();
    }

    @Test
    void savesManualAnalysisAndPreservesOfficialLatest()
            throws Exception {

        long officialId =
                snapshots.saveAndFlush(
                        new RiskSnapshot(
                                projectId,
                                BASE,
                                NOW.minusSeconds(10),
                                "PDF01-2",
                                BASE.plusDays(9),
                                BASE.plusDays(9),
                                0,
                                1))
                        .getId();

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        officialId,
                        NOW.minusSeconds(10)));

        // 기준 계획 승인
        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-baseline",
                        pm,
                        body("expectedVersion", 0)));

        // 2영업일 기준 수동 분석 실행
        JsonNode analysis =
                analyze(
                        pm,
                        "2026-12-10",
                        "2026-12-11");

        long snapshotId =
                analysis.get("snapshotId").asLong();

        assertThat(snapshotId)
                .isNotEqualTo(officialId);

        assertThat(analysis.get("baseDate").asString())
                .isEqualTo("2026-12-09");

        assertThat(analysis.get("startDate").asString())
                .isEqualTo("2026-12-10");

        assertThat(analysis.get("endDate").asString())
                .isEqualTo("2026-12-11");

        assertThat(analysis.get("workdays").asInt())
                .isEqualTo(2);

        assertThat(
                analysis.get("result")
                        .get("riskScore")
                        .isNull())
                .isFalse();

        assertThat(
                analysis.get("assignees")
                        .get(0)
                        .get("availableMd")
                        .decimalValue())
                .isEqualByComparingTo("2");

        // DB에 수동 분석 정보가 저장되었는지 확인
        RiskSnapshot snapshot =
                snapshots.findById(snapshotId)
                        .orElseThrow();

        assertThat(snapshot.isManualAnalysis())
                .isTrue();

        assertThat(snapshot.getAnalysisRequestedBy())
                .isEqualTo(creator.getId());

        assertThat(snapshot.getAnalysisInput())
                .isNotBlank();

        // JSONB에 저장한 실제 엔진 입력을 역직렬화한다.
        RiskInput restored =
                jsonMapper.readValue(
                        snapshot.getAnalysisInput(),
                        RiskInput.class);

        assertThat(restored.projectId())
                .isEqualTo(projectId);

        assertThat(restored.analysisPeriod().startDate())
                .isEqualTo(BASE.plusDays(1));

        assertThat(restored.analysisPeriod().endDate())
                .isEqualTo(BASE.plusDays(2));

        assertThat(restored.projectTasks())
                .hasSize(1);

        // 저장 데이터 조회
        JsonNode detail =
                readResponse(
                        getAs(
                                pm,
                                DETAIL,
                                projectId,
                                snapshotId));

        assertThat(detail.get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        assertThat(detail.get("analysisInput"))
                .isNull();

        // 수동 분석 이력 조회
        JsonNode history =
                readResponse(
                        getAs(
                                pm,
                                ANALYSES,
                                projectId));

        assertThat(
                history.get("items")
                        .get(0)
                        .get("snapshotId").asLong())
                .isEqualTo(snapshotId);

        // 기존 공식 점수 이력에 수동 분석이 섞이지 않는다.
        JsonNode officialHistory =
                readResponse(
                        getAs(
                                pm,
                                SCORE_HISTORY,
                                projectId));

        assertThat(
                officialHistory.get("items")
                        .valueStream()
                        .map(row -> row.get("snapshotId").asLong())
                        .toList())
                .doesNotContain(snapshotId);

        // 대시보드 최신 자동 분석 포인터는 유지된다.
        assertThat(
                latest.findById(projectId)
                        .orElseThrow()
                        .getSnapshotId())
                .isEqualTo(officialId);
    }

    @Test
    void usesDefaultFiveBusinessDaysWhenPeriodIsOmitted()
            throws Exception {

        JsonNode result =
                readResponse(
                        postJson(
                                PROJECTS + "/" + projectId
                                        + "/risk-analyses",
                                pm,
                                Map.of()));

        assertThat(result.get("startDate").asString())
                .isEqualTo("2026-12-10");

        assertThat(result.get("endDate").asString())
                .isEqualTo("2026-12-16");

        assertThat(result.get("workdays").asInt())
                .isEqualTo(5);
    }

    @Test
    void rejectsNonPmAndInvalidPeriod()
            throws Exception {

        Cookie member = loginAs(developer);

        expectError(
                getAs(
                        member,
                        ANALYSES,
                        projectId),
                ErrorCode.PROJECT_PM_ONLY);

        expectError(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-analyses",
                        member,
                        body(
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11")),
                ErrorCode.PROJECT_PM_ONLY);

        expectError(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-analyses",
                        pm,
                        body(
                                "startDate", "2026-12-18",
                                "endDate", "2026-12-10")),
                ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
    }

    @Test
    void cannotReadAnotherProjectsManualAnalysis()
            throws Exception {

        JsonNode result =
                analyze(
                        pm,
                        "2026-12-10",
                        "2026-12-11");

        long snapshotId =
                result.get("snapshotId").asLong();

        long otherProject =
                createProject(
                        validCreateBody("RISK-MANUAL-2"));

        expectError(
                getAs(
                        pm,
                        DETAIL,
                        otherProject,
                        snapshotId),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    private JsonNode analyze(
            final Cookie cookie,
            final String start,
            final String end)
            throws Exception {

        return readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/risk-analyses",
                        cookie,
                        body(
                                "startDate", start,
                                "endDate", end)));
    }

    private void createTask()
            throws Exception {

        readResponse(
                postJson(
                        PROJECTS + "/" + projectId
                                + "/wbs/tasks",
                        pm,
                        body(
                                "requestId", newRequestId(),
                                "parentTaskId", null,
                                "name", "리스크 분석 대상 업무",
                                "assigneeUserId", developer.getId(),
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11",
                                "estimatedEffort", 4.0)));
    }
}