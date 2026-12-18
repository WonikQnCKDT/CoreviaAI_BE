package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;

import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;

import org.wonik.global.common.exception.ErrorCode;

@SpringBootTest(
        properties = "app.ai.risk-response.enabled=false"
)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskMitigationApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final LocalDate DATE =
            LocalDate.of(2026, 12, 16);

    private static final Instant AT =
            Instant.parse("2026-12-16T08:00:00Z");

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

        projectId = createProject(
                validCreateBody("RISK-RESPONSE-1")
        );

        pm = loginAs(creator);

        member = loginAs(developer);
    }

    /**
     * 동일한 분석 스냅샷을 기준으로
     * 일정 지연, 과부하, 일정 영향도 대응 방안을 생성한다.
     */
    @Test
    void returnsRecommendationsFromSameSnapshot()
            throws Exception {

        final long snapshotId = createRiskSnapshot();

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        snapshotId,
                        AT
                )
        );

        final var result = readResponse(
                postJson(
                        responseUrl(projectId),
                        pm,
                        Map.of()
                )
        );

        assertThat(
                result.get("projectId").asLong()
        ).isEqualTo(projectId);

        assertThat(
                result.get("snapshotId").asLong()
        ).isEqualTo(snapshotId);

        assertThat(
                result.get("source").asString()
        ).isEqualTo("RULE_BASED");

        assertThat(
                result.get("delayCandidateCount").asInt()
        ).isEqualTo(1);

        assertThat(
                result.get("overloadCandidateCount").asInt()
        ).isEqualTo(1);

        assertThat(
                result.get("impactCandidateCount").asInt()
        ).isEqualTo(1);

        final var recommendations =
                result.get("recommendations");

        assertThat(recommendations.size()).isEqualTo(3);

        assertThat(recommendations.valueStream()
                .map(item ->
                        item.get("type").asString()
                )
                .toList()
        ).containsExactly(
                "DELAY",
                "OVERLOAD",
                "IMPACT"
        );

        assertThat(
                recommendations.get(0)
                        .get("priority").asInt()
        ).isEqualTo(1);

        assertThat(
                recommendations.get(0)
                        .get("targetId").asLong()
        ).isEqualTo(101L);

        assertThat(
                recommendations.get(1)
                        .get("targetId").asLong()
        ).isEqualTo(developer.getId());

        assertThat(
                recommendations.get(2)
                        .get("targetId").asLong()
        ).isEqualTo(101L);

        assertThat(
                result.get("sourceUrl").asString()
        ).contains(
                "snapshotId=" + snapshotId
        );

        // 대응 방안 생성이 최신 분석 결과를 변경하지 않는지 확인
        assertThat(
                latest.findById(projectId)
                        .orElseThrow()
                        .getSnapshotId()
        ).isEqualTo(snapshotId);
    }

    /**
     * 프로젝트 조회 권한을 가진 일반 구성원도
     * PM과 동일한 대응 방안을 생성할 수 있다.
     */
    @Test
    void allowsNonPmUser()
            throws Exception {

        final long snapshotId =
                createRiskSnapshot();

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        snapshotId,
                        AT
                )
        );

        final long snapshotCount =
                snapshots.count();

        final long taskResultCount =
                tasks.count();

        final long personLoadCount =
                loads.count();

        // PM의 대응 방안 조회
        final var pmResult =
                readResponse(
                        postJson(
                                responseUrl(projectId),
                                pm,
                                Map.of()
                        )
                );

        // 프로젝트 구성원의 대응 방안 조회
        final var memberResult =
                readResponse(
                        postJson(
                                responseUrl(projectId),
                                member,
                                Map.of()
                        )
                );

        // 규칙 기반 대응 방안은 동일한 스냅샷에서
        // PM과 일반 구성원에게 동일한 결과를 제공한다.
        assertThat(memberResult)
                .isEqualTo(pmResult);

        assertThat(
                memberResult.get("projectId").asLong()
        ).isEqualTo(projectId);

        assertThat(
                memberResult.get("snapshotId").asLong()
        ).isEqualTo(snapshotId);

        assertThat(
                memberResult.get("source").asString()
        ).isEqualTo("RULE_BASED");

        assertThat(
                memberResult.get("delayCandidateCount").asInt()
        ).isEqualTo(1);

        assertThat(
                memberResult.get("overloadCandidateCount").asInt()
        ).isEqualTo(1);

        assertThat(
                memberResult.get("impactCandidateCount").asInt()
        ).isEqualTo(1);

        assertThat(
                memberResult.get("recommendations").size()
        ).isEqualTo(3);

        // 일반 구성원도 개인별 과부하 대응안을 확인한다.
        assertThat(
                memberResult.get("recommendations")
                        .get(1)
                        .get("targetId")
                        .asLong()
        ).isEqualTo(developer.getId());

        // 원본 분석 스냅샷과 분석 결과 개수가 변경되지 않는다.
        assertThat(snapshots.count())
                .isEqualTo(snapshotCount);

        assertThat(tasks.count())
                .isEqualTo(taskResultCount);

        assertThat(loads.count())
                .isEqualTo(personLoadCount);

        // 최신 분석 결과를 변경하지 않는다.
        assertThat(
                latest.findById(projectId)
                        .orElseThrow()
                        .getSnapshotId()
        ).isEqualTo(snapshotId);
    }

    /**
     * 일반 구성원도 특정 분석 이력을 기준으로
     * 대응 방안을 생성할 수 있다.
     */
    @Test
    void allowsMemberToRequestSelectedSnapshot()
            throws Exception {

        final long snapshotId =
                createRiskSnapshot();

        final var result =
                readResponse(
                        postJson(
                                responseUrl(projectId)
                                        + "?snapshotId="
                                        + snapshotId,
                                member,
                                Map.of()
                        )
                );

        assertThat(
                result.get("projectId").asLong()
        ).isEqualTo(projectId);

        assertThat(
                result.get("snapshotId").asLong()
        ).isEqualTo(snapshotId);

        assertThat(
                result.get("recommendations").size()
        ).isEqualTo(3);

        assertThat(
                result.get("sourceUrl").asString()
        ).contains(
                "snapshotId=" + snapshotId
        );
    }

    @Test
    void rejectsMissingSnapshot()
            throws Exception {

        expectError(
                postJson(
                        responseUrl(projectId),
                        pm,
                        Map.of()
                ),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND
        );
    }

    /**
     * 프로젝트 조회 권한이 있어도
     * 존재하지 않는 분석 결과는 생성할 수 없다.
     */
    @Test
    void rejectsMissingSnapshotForMember()
            throws Exception {

        expectError(
                postJson(
                        responseUrl(projectId),
                        member,
                        Map.of()
                ),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND
        );
    }

    /**
     * 다른 프로젝트의 분석 결과는
     * PM과 일반 구성원 모두 조회할 수 없다.
     */
    @Test
    void rejectsSnapshotFromAnotherProject()
            throws Exception {

        final long otherProjectId =
                createProject(
                        validCreateBody("RISK-RESPONSE-2")
                );

        final long foreignSnapshotId =
                snapshots.saveAndFlush(
                        new RiskSnapshot(
                                otherProjectId,
                                DATE,
                                AT,
                                "PDF01-2",
                                DATE.plusDays(2),
                                DATE.plusDays(3),
                                1,
                                1
                        )
                ).getId();

        expectError(
                postJson(
                        responseUrl(projectId)
                                + "?snapshotId="
                                + foreignSnapshotId,
                        pm,
                        Map.of()
                ),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND
        );

        expectError(
                postJson(
                        responseUrl(projectId)
                                + "?snapshotId="
                                + foreignSnapshotId,
                        member,
                        Map.of()
                ),
                ErrorCode.RISK_SNAPSHOT_NOT_FOUND
        );
    }

    private long createRiskSnapshot() {

        final long snapshotId =
                snapshots.saveAndFlush(
                        new RiskSnapshot(
                                projectId,
                                DATE,
                                AT,
                                "PDF01-2",
                                DATE.plusDays(2),
                                DATE.plusDays(3),
                                1,
                                2
                        )
                ).getId();

        final BigDecimal zero = BigDecimal.ZERO;
        final BigDecimal one = BigDecimal.ONE;

        tasks.saveAllAndFlush(
                List.of(

                        new RiskTaskResult(
                                snapshotId,
                                101L,
                                DelayJudgment.DELAY_OCCURRED,
                                ImpactStatus.PROJECT_END,
                                5,
                                5,
                                0,
                                new BigDecimal("100"),
                                new BigDecimal("-20"),
                                new BigDecimal("80"),
                                one,
                                zero,
                                one,
                                null,
                                true,
                                1,
                                1,
                                DATE.plusDays(3),
                                1,
                                0,
                                0,
                                0,
                                1,
                                1,
                                ImpactCause.SELF_DELAY
                        ),

                        new RiskTaskResult(
                                snapshotId,
                                102L,
                                DelayJudgment.NORMAL,
                                ImpactStatus.NONE,
                                5,
                                1,
                                4,
                                new BigDecimal("20"),
                                zero,
                                new BigDecimal("20"),
                                one,
                                one,
                                zero,
                                new BigDecimal("100"),
                                false,
                                0,
                                1,
                                DATE.plusDays(1),
                                0,
                                0,
                                0,
                                0,
                                0,
                                0,
                                ImpactCause.NO_DELAY
                        )
                )
        );

        loads.saveAndFlush(
                new RiskPersonLoadResult(
                        snapshotId,
                        developer.getId(),
                        new BigDecimal("6"),
                        new BigDecimal("5"),
                        one,
                        new BigDecimal("120"),
                        OverloadJudge.Judgment.OVERLOAD_RISK
                )
        );

        return snapshotId;
    }

    private static String responseUrl(
            final long projectId
    ) {

        return "/api/projects/"
                + projectId
                + "/risk-response";
    }
}