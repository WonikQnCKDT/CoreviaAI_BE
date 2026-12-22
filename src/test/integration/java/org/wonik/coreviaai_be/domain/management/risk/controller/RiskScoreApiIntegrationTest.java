package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskScoreApiIntegrationTest extends ProjectApiTestSupport {

    private static final String SCORE =
            PROJECTS + "/{projectId}/risk-score";

    private static final String HISTORY =
            SCORE + "/history";

    private static final Instant AT =
            Instant.parse("2026-12-16T08:00:00Z");

    private static final LocalDate DATE =
            LocalDate.of(2026, 12, 16);

    @Autowired
    private RiskSnapshotRepository snapshots;

    @Autowired
    private ProjectRiskLatestRepository latest;

    @Autowired
    private RiskTaskResultRepository tasks;

    @Autowired
    private RiskPersonLoadResultRepository loads;

    private long projectId;
    private Cookie pm;
    private Cookie member;

    @BeforeEach
    void prepareProject() throws Exception {

        projectId =
                createProject(
                        validCreateBody("RISK-SCORE-1"));

        pm = loginAs(creator);
        member = loginAs(developer);
    }

    @Test
    void latestAndPastUseStoredScoreAndAllowMemberBasis() throws Exception {

        assertThat(readResponse(
                getAs(pm, SCORE, projectId)).isNull())
                .isTrue();

        var empty =
                readResponse(
                        getAs(pm, HISTORY, projectId));

        assertThat(empty.get("items"))
                .isEmpty();

        assertThat(empty.get("hasNext").asBoolean())
                .isFalse();

        var older = snapshot(
                projectId,
                AT.minusSeconds(1),
                null,
                null);

        var current = snapshot(
                projectId,
                AT,
                new BigDecimal("39.807142857142857"),
                basis("V1"));

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        current,
                        AT));

        var result =
                readResponse(
                        getAs(pm, SCORE, projectId));

        assertThat(result.get("snapshotId").asLong())
                .isEqualTo(current);

        assertThat(result.get("riskScore").asInt())
                .isEqualTo(40);

        assertThat(result.get("scoreBasis")
                .get("peakLoadPct").asDouble())
                .isEqualTo(116);

        assertThat(result.get("scoreBasis")
                .get("planVersion").asString())
                .isEqualTo("V1");

        // PM이 아닌 구성원도 동일한 산정 근거 조회
        var memberBasis =
                readResponse(
                        getAs(member, SCORE, projectId))
                        .get("scoreBasis");

        assertThat(memberBasis)
                .isEqualTo(result.get("scoreBasis"));

        assertThat(memberBasis.get("overloaded").asInt())
                .isEqualTo(1);

        assertThat(memberBasis.get("approvedTasks").asInt())
                .isEqualTo(7);

        var previous =
                readResponse(
                        getAs(
                                pm,
                                SCORE + "?snapshotId={snapshotId}",
                                projectId,
                                older));

        assertThat(previous.get("snapshotId").asLong())
                .isEqualTo(older);

        assertThat(previous.get("riskScore").isNull())
                .isTrue();

        assertThat(previous.get("scoreBasis").isNull())
                .isTrue();

        assertThat(latest.findById(projectId)
                .orElseThrow().getSnapshotId())
                .isEqualTo(current);
    }

    @Test
    void companyPublicProjectAllowsNonMemberRiskDetails() throws Exception {

        var body =
                validCreateBody("RISK-PUBLIC-1");

        body.put("visibility", "COMPANY");

        long publicId = createProject(body);

        long snapshotId = snapshot(
                publicId,
                AT,
                new BigDecimal("39.807"),
                basis("V1"));

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        publicId,
                        snapshotId,
                        AT));

        var result =
                readResponse(
                        getAs(
                                loginAs(outsider),
                                SCORE,
                                publicId));

        assertThat(result.get("riskScore").asInt())
                .isEqualTo(40);

        assertThat(result.get("scoreBasis")
                .get("approvedTasks").asInt())
                .isEqualTo(7);

        assertThat(result.get("scoreBasis")
                .get("overloaded").asInt())
                .isEqualTo(1);

        assertThat(result.get("scoreBasis")
                .get("peakLoadPct").asDouble())
                .isEqualTo(116);
    }

    @Test
    void historyPaginatesIdenticalTimestampsAndDoesNotReadOtherProject() throws Exception {

        long first =
                snapshot(projectId, AT, null, null);

        long second =
                snapshot(
                        projectId,
                        AT,
                        new BigDecimal("39.807"),
                        basis("V1"));

        long third =
                snapshot(
                        projectId,
                        AT,
                        BigDecimal.ZERO,
                        zeroBasis());

        long otherProject =
                createProject(
                        validCreateBody("RISK-SCORE-2"));

        long foreign =
                snapshot(
                        otherProject,
                        AT,
                        new BigDecimal("39.807"),
                        basis("V1"));

        var page1 =
                readResponse(
                        getAs(
                                member,
                                HISTORY + "?size=2",
                                projectId));

        assertThat(ids(page1))
                .containsExactly(third, second);
        assertThat(page1.get("items").get(0).get("analysisVersion").asLong()).isEqualTo(3L);
        assertThat(page1.get("items").get(1).get("analysisVersion").asLong()).isEqualTo(2L);

        assertThat(page1.get("items").get(0)
                .get("riskScore").asInt())
                .isZero();

        assertThat(page1.get("items").get(1)
                .get("riskScore").asInt())
                .isEqualTo(40);

        assertThat(page1.get("hasNext").asBoolean())
                .isTrue();

        String cursor =
                page1.get("nextCursor").asString();

        var page2 =
                readResponse(
                        getAs(
                                member,
                                HISTORY + "?size=2&cursor={cursor}",
                                projectId,
                                cursor));

        assertThat(ids(page2))
                .containsExactly(first);
        assertThat(page2.get("items").get(0).get("analysisVersion").asLong()).isEqualTo(1L);

        assertThat(page2.get("items").get(0)
                .get("riskScore").isNull())
                .isTrue();

        assertThat(page2.get("hasNext").asBoolean())
                .isFalse();

        assertThat(page2.get("nextCursor").isNull())
                .isTrue();

        // 다른 프로젝트의 스냅샷 참조 차단
        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        foreign,
                        AT));

        assertThat(readResponse(
                getAs(pm, SCORE, projectId)).isNull())
                .isTrue();

        expectError(
                getAs(
                        pm,
                        SCORE + "?snapshotId={snapshotId}",
                        projectId,
                        foreign),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);

        expectError(
                getAs(
                        pm,
                        HISTORY + "?size=2&cursor={cursor}",
                        otherProject,
                        cursor),
                ErrorCode.INVALID_CURSOR);

        expectError(
                getAs(
                        pm,
                        HISTORY + "?cursor={cursor}",
                        projectId,
                        "not-valid"),
                ErrorCode.INVALID_CURSOR);

        getAs(pm, HISTORY + "?size=101", projectId)
                .andExpect(status().isBadRequest());

        getAs(pm, SCORE + "?snapshotId=0", projectId)
                .andExpect(status().isBadRequest());
    }

    @Test
    void nonVisibleProjectIsNotAccessible() throws Exception {

        var body =
                validCreateBody("RISK-SCORE-PRIVATE");

        body.put("visibility", "MEMBERS_ONLY");

        long privateId =
                createProject(body);

        snapshot(
                privateId,
                AT,
                BigDecimal.ZERO,
                zeroBasis());

        expectError(
                getAs(
                        loginAs(outsider),
                        SCORE,
                        privateId),
                ErrorCode.PROJECT_NOT_FOUND);

        expectError(
                getAs(
                        loginAs(outsider),
                        HISTORY,
                        privateId),
                ErrorCode.PROJECT_NOT_FOUND);
    }

    @Test
    void dashboardListAndDetailReadSameSnapshotForVisibleUsers() throws Exception {

        final long other =
                createProject(
                        validCreateBody("RISK-DASH-EMPTY"));

        final long current =
                snapshots.saveAndFlush(
                        new RiskSnapshot(
                                projectId,
                                DATE,
                                AT,
                                "PDF01-2",
                                DATE.plusDays(2),
                                DATE.plusDays(3),
                                1,
                                2))
                        .getId();

        final long older =
                snapshot(
                        projectId,
                        AT.minusSeconds(1),
                        null,
                        null);

        final var zero = BigDecimal.ZERO;
        final var one = BigDecimal.ONE;

        tasks.saveAllAndFlush(List.of(

                new RiskTaskResult(
                        current,
                        101L,
                        DelayJudgment.DELAY_OCCURRED,
                        ImpactStatus.PROJECT_END,
                        5, 5, 0,
                        new BigDecimal("100"),
                        new BigDecimal("-20"),
                        one, one, zero, one, null,
                        true,
                        1, 1,
                        DATE.plusDays(3),
                        1, 0, 0, 0, 1, 1,
                        ImpactCause.SELF_DELAY),

                new RiskTaskResult(
                        current,
                        102L,
                        DelayJudgment.NORMAL,
                        ImpactStatus.NONE,
                        5, 1, 4,
                        new BigDecimal("20"),
                        zero, one, one, one, zero,
                        new BigDecimal("100"),
                        false,
                        0, 1,
                        DATE.plusDays(1),
                        0, 0, 0, 0, 0, 0,
                        ImpactCause.NO_DELAY),

                new RiskTaskResult(
                        older,
                        103L,
                        DelayJudgment.DELAY_RISK,
                        ImpactStatus.NONE,
                        5, 1, 4,
                        zero, zero, zero,
                        one, zero, one, null,
                        true,
                        0, 1,
                        DATE.plusDays(1),
                        0, 0, 0, 0, 0, 0,
                        ImpactCause.NO_DELAY)));

        loads.saveAndFlush(
                new RiskPersonLoadResult(
                        current,
                        developer.getId(),
                        new BigDecimal("6"),
                        new BigDecimal("5"),
                        one,
                        new BigDecimal("120"),
                        OverloadJudge.Judgment.OVERLOAD_RISK));

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        current,
                        AT));

        var detail =
                readResponse(
                        getAs(
                                pm,
                                SCORE + "?includeTasks=true",
                                projectId));

        var summary = detail.get("summary");

        assertThat(summary.get("delayOccurred").asLong())
                .isEqualTo(1);

        assertThat(summary.get("delayRisk").asLong())
                .isZero();

        assertThat(summary.get("normal").asLong())
                .isEqualTo(1);

        assertThat(summary.get("projectEndImpact").asLong())
                .isEqualTo(1);

        assertThat(summary.get("overloadedCount").asLong())
                .isEqualTo(1);

        assertThat(detail.get("riskScore").isNull())
                .isTrue();

        assertThat(detail.get("tasks")
                .valueStream()
                .map(t -> t.get("taskId").asLong())
                .toList())
                .containsExactly(101L, 102L);

        assertThat(detail.get("tasks").get(0)
                .get("impactCause").asString())
                .isEqualTo("SELF_DELAY");

        assertThat(detail.get("tasks").get(0)
                .get("d09").decimalValue())
                .isEqualByComparingTo(one);

        var list =
                readResponse(
                        getAs(pm, PROJECTS + "?size=20"));

        assertThat(projectIn(list, projectId).get("risk"))
                .isEqualTo(summary);

        assertThat(projectIn(list, other)
                .get("risk").isNull())
                .isTrue();

        // 공개 범위 내 일반 구성원도 동일한 요약 조회
        var memberDetail =
                readResponse(
                        getAs(member, SCORE, projectId));

        assertThat(memberDetail.get("summary"))
                .isEqualTo(summary);

        assertThat(memberDetail.get("summary")
                .get("overloadedCount").asLong())
                .isEqualTo(1);

        assertThat(memberDetail.get("tasks").isNull())
                .isTrue();

        var memberList =
                readResponse(
                        getAs(
                                member,
                                PROJECTS + "?size=20"));

        assertThat(projectIn(memberList, projectId)
                .get("risk"))
                .isEqualTo(memberDetail.get("summary"));

        var past =
                readResponse(
                        getAs(
                                pm,
                                SCORE + "?snapshotId={snapshotId}&includeTasks=true",
                                projectId,
                                older));

        assertThat(past.get("summary")
                .get("delayRisk").asLong())
                .isEqualTo(1);

        assertThat(past.get("tasks").get(0)
                .get("taskId").asLong())
                .isEqualTo(103L);

        assertThat(latest.findById(projectId)
                .orElseThrow().getSnapshotId())
                .isEqualTo(current);
    }

    private static JsonNode projectIn(
            final JsonNode page,
            final long id) {

        return page.get("items")

                .valueStream()

                .filter(p ->
                        p.get("id").asLong() == id)

                .findFirst()
                .orElseThrow();
    }

    private long snapshot(
            final long id,
            final Instant at,
            final BigDecimal score,
            final RiskScoreBasis basis) {

        return snapshots.saveAndFlush(
                new RiskSnapshot(

                        id,
                        DATE,
                        at,
                        "PDF01-2",
                        DATE.plusDays(2),
                        DATE.plusDays(3),
                        1,
                        7,
                        score,

                        basis == null
                                ? null
                                : jsonMapper.writeValueAsString(basis)))

                .getId();
    }

    private static List<Long> ids(
            final JsonNode page) {

        return page.get("items")
                .valueStream()
                .map(it ->
                        it.get("snapshotId").asLong())
                .toList();
    }

    private static RiskScoreBasis basis(
            final String version) {

        return new RiskScoreBasis(

                "S1",
                version,
                DATE.plusDays(2),

                7, 4, 2,
                1, 1, 1, 1,

                new BigDecimal("116"),

                1, 2, 3,

                new BigDecimal("8.571428571"),
                new BigDecimal("6.95"),
                new BigDecimal("24.285714286"));
    }

    private static RiskScoreBasis zeroBasis() {

        return new RiskScoreBasis(

                "S1",
                "V2",
                DATE.plusDays(2),

                7, 4, 2,
                0, 0, 0, 0,

                BigDecimal.ZERO,

                0, 0, 0,

                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);
    }
}