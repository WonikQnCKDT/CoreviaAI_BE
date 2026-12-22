package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.ObjectMapper;

class RiskScoreQueryServiceTest {

    private static final long PROJECT = 1L;
    private static final long VIEWER = 11L;

    private static final Instant AT =
            Instant.parse("2026-12-16T08:00:00Z");

    private final ProjectAccessPolicy access =
            mock(ProjectAccessPolicy.class);

    private final RiskSnapshotRepository snapshots =
            mock(RiskSnapshotRepository.class);

    private final ObjectMapper mapper =
            mock(ObjectMapper.class);

    private final RiskScoreQueryService service =
            new RiskScoreQueryService(
                    access,
                    snapshots,
                    mapper,
                    mock(RiskDashboardQueryService.class));

    @Test
    void returnsNullForNoSnapshotAnd404ForSpecifiedMissingSnapshot() {

        when(snapshots.findLatestForProject(PROJECT))
                .thenReturn(Optional.empty());

        assertThat(service.find(VIEWER, PROJECT, null))
                .isNull();

        when(snapshots.findByProjectIdAndId(PROJECT, 9L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.find(VIEWER, PROJECT, 9L))
                .isInstanceOfSatisfying(
                        CustomException.class,
                        ex -> assertThat(ex.getErrorCode())
                                .isEqualTo(
                                        ErrorCode.RISK_SNAPSHOT_NOT_FOUND));
    }

    @Test
    void distinguishesZeroFromUnscoredAndLimitsRestrictedViewerBasis() {

        allowRiskDetails(false);

        var scored = row(9L, BigDecimal.ZERO);
        var unscored = row(8L, null);

        when(snapshots.findLatestForProject(PROJECT))
                .thenReturn(Optional.of(scored));

        when(snapshots.findByProjectIdAndId(PROJECT, 8L))
                .thenReturn(Optional.of(unscored));

        var current = service.find(
                VIEWER,
                PROJECT,
                null);

        assertThat(current.riskScore()).isZero();

        assertThat(current.scoreBasis().planVersion())
                .isEqualTo("V1");

        assertThat(current.scoreBasis().overloaded())
                .isNull();

        assertThat(current.scoreBasis().delayPoints())
                .isNull();

        assertThat(current.scoreBasis().approvedTasks())
                .isNull();

        var previous = service.find(
                VIEWER,
                PROJECT,
                8L);

        assertThat(previous.snapshotId())
                .isEqualTo(8L);

        assertThat(previous.riskScore())
                .isNull();

        assertThat(previous.scoreBasis())
                .isNull();
    }

    @Test
    void authorizedViewerGetsStoredBasisAndSameRoundedScoreInHistory() {

        allowRiskDetails(true);

        var row = row(
                9L,
                new BigDecimal("39.807142857"));

        when(snapshots.findLatestForProject(PROJECT))
                .thenReturn(Optional.of(row));

        when(snapshots.findScoreHistory(
                PROJECT,
                PageRequest.of(0, 21)))
                .thenReturn(List.of(row));
        when(snapshots.countOfficialThrough(PROJECT, AT, 9L)).thenReturn(1L);

        var current =
                service.find(VIEWER, PROJECT, null);

        assertThat(current.riskScore())
                .isEqualTo(40);

        assertThat(current.scoreBasis().overloaded())
                .isEqualTo(1);

        assertThat(current.scoreBasis().peakLoadPct())
                .isEqualByComparingTo("116");

        var history =
                service.history(
                        VIEWER,
                        PROJECT,
                        null,
                        20);

        assertThat(history.items().get(0).riskScore())
                .isEqualTo(40);

        assertThat(history.items().get(0).planVersion())
                .isEqualTo("V1");

        assertThat(history.items().get(0).analysisVersion()).isEqualTo(1L);

        assertThat(history.hasNext())
                .isFalse();

        assertThat(history.nextCursor())
                .isNull();
    }

    @Test
    void allowsVisibleNonPmViewerToReadDetailedBasis() {

        allowRiskDetails(true);

        when(access.isPm(VIEWER, PROJECT))
                .thenReturn(false);

        var snapshot =
                row(9L, new BigDecimal("39.807"));

        when(snapshots.findLatestForProject(PROJECT))
                .thenReturn(Optional.of(snapshot));

        var result =
                service.find(VIEWER, PROJECT, null);

        assertThat(result.scoreBasis().overloaded())
                .isEqualTo(1);

        assertThat(result.scoreBasis().approvedTasks())
                .isEqualTo(7);

        assertThat(result.scoreBasis().delayPoints())
                .isEqualByComparingTo("8.57");

        assertThat(result.scoreBasis().loadPoints())
                .isEqualByComparingTo("6.95");
    }

    @Test
    void keysetCursorUsesLastVisibleRowAndRejectsOtherProject() {

        var latest = row(12L, null);
        var second = row(11L, null);
        var third = row(10L, null);

        when(snapshots.findScoreHistory(
                PROJECT,
                PageRequest.of(0, 3)))
                .thenReturn(List.of(latest, second, third));
        when(snapshots.countOfficialThrough(PROJECT, AT, 11L)).thenReturn(2L);

        var first =
                service.history(
                        VIEWER,
                        PROJECT,
                        null,
                        2);

        assertThat(first.hasNext())
                .isTrue();

        assertThat(first.items())
                .extracting(item -> item.snapshotId())
                .containsExactly(12L, 11L);
        assertThat(first.items()).extracting(item -> item.analysisVersion())
                .containsExactly(3L, 2L);

        when(snapshots.findScoreHistoryAfter(
                PROJECT,
                AT,
                11L,
                PageRequest.of(0, 3)))
                .thenReturn(List.of(third));
        when(snapshots.countOfficialThrough(PROJECT, AT, 10L)).thenReturn(1L);

        var next =
                service.history(
                        VIEWER,
                        PROJECT,
                        first.nextCursor(),
                        2);

        assertThat(next.items())
                .extracting(item -> item.snapshotId())
                .containsExactly(10L);
        assertThat(next.items().get(0).analysisVersion()).isEqualTo(1L);

        assertThat(next.hasNext())
                .isFalse();

        assertThatThrownBy(() ->
                service.history(
                        VIEWER,
                        2L,
                        first.nextCursor(),
                        2))
                .isInstanceOfSatisfying(
                        CustomException.class,
                        ex -> assertThat(ex.getErrorCode())
                                .isEqualTo(ErrorCode.INVALID_CURSOR));

        assertThatThrownBy(() ->
                service.history(
                        VIEWER,
                        PROJECT,
                        "!!!",
                        2))
                .isInstanceOfSatisfying(
                        CustomException.class,
                        ex -> assertThat(ex.getErrorCode())
                                .isEqualTo(ErrorCode.INVALID_CURSOR));
    }

    @Test
    void invisibleProjectCannotReachPersistence() {

        when(access.getVisibleProject(VIEWER, PROJECT))
                .thenThrow(
                        new CustomException(
                                ErrorCode.PROJECT_NOT_FOUND));

        assertThatThrownBy(() ->
                service.find(VIEWER, PROJECT, null))
                .isInstanceOf(CustomException.class);

        assertThatThrownBy(() ->
                service.history(
                        VIEWER,
                        PROJECT,
                        null,
                        20))
                .isInstanceOf(CustomException.class);

        verifyNoInteractions(snapshots, mapper);
    }

    private void allowRiskDetails(final boolean allowed) {

        when(access.canViewRiskDetails(VIEWER, PROJECT))
                .thenReturn(allowed);
    }

    private RiskSnapshot row(
            final long id,
            final BigDecimal score) {

        var row = mock(RiskSnapshot.class);

        when(row.getId())
                .thenReturn(id);

        when(row.getBaseDate())
                .thenReturn(
                        LocalDate.of(2026, 12, 16));

        when(row.getCalculatedAt())
                .thenReturn(AT);

        when(row.getRuleVersion())
                .thenReturn("PDF01-2");

        when(row.getRiskScore())
                .thenReturn(score);

        if (score != null) {

            when(row.getScoreBasis())
                    .thenReturn("stored-basis");

            when(mapper.readValue(
                    "stored-basis",
                    RiskScoreBasis.class))

                    .thenReturn(new RiskScoreBasis(

                            "S1",
                            "V1",
                            LocalDate.of(2026, 12, 18),

                            7, 4, 2,
                            1, 1, 1, 1,

                            new BigDecimal("116"),

                            1, 2, 3,

                            new BigDecimal("8.57"),
                            new BigDecimal("6.95"),
                            new BigDecimal("24.29")));
        }

        return row;
    }
}