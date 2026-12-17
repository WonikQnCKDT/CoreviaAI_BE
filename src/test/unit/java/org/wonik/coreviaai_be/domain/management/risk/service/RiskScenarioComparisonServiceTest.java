package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.SimulationView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class RiskScenarioComparisonServiceTest {

    private static final Long VIEWER_ID = 1L;
    private static final Long PROJECT_ID = 10L;
    private static final Long SNAPSHOT_ID = 100L;

    private RiskScenarioService scenarioService;

    private RiskScenarioComparisonService comparisonService;

    @BeforeEach
    void setUp() {

        scenarioService =
                mock(RiskScenarioService.class);

        comparisonService =
                new RiskScenarioComparisonService(
                        scenarioService);
    }

    @Test
    void returnsScenariosInRequestedOrder() {

        registerScenario(1L, "12.5");
        registerScenario(2L, "20.3");
        registerScenario(3L, "8.2");

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(3L, 1L, 2L));

        assertThat(result.projectId())
                .isEqualTo(PROJECT_ID);

        assertThat(result.baseSnapshotId())
                .isEqualTo(SNAPSHOT_ID);

        assertThat(result.scenarioCount())
                .isEqualTo(3);

        assertThat(result.scenarios())
                .extracting(ScenarioView::scenarioId)
                .containsExactly(3L, 1L, 2L);

        assertThat(result.bestScenarioIds())
                .containsExactly(2L);

        assertThat(result.maxRiskReduction())
                .isEqualByComparingTo("20.3");
    }

    @Test
    void selectsBestUsingExactRiskReduction() {

        registerScenario(1L, "12.31");
        registerScenario(2L, "12.49");

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L));

        assertThat(result.bestScenarioIds())
                .containsExactly(2L);

        assertThat(result.maxRiskReduction())
                .isEqualByComparingTo("12.49");
    }

    @Test
    void returnsAllBestScenariosWhenTied() {

        registerScenario(1L, "15.0");
        registerScenario(2L, "15.00");
        registerScenario(3L, "10.0");

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L, 3L));

        assertThat(result.bestScenarioIds())
                .containsExactly(1L, 2L);
    }

    @Test
    void doesNotSelectBestWithoutImprovement() {

        registerScenario(1L, "0");
        registerScenario(2L, "-5");

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L));

        assertThat(result.maxRiskReduction())
                .isZero();

        assertThat(result.bestScenarioIds())
                .isEmpty();
    }

    @Test
    void excludesUnscoredScenarioFromBestSelection() {

        registerScenario(1L, null);
        registerScenario(2L, "10");

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L));

        assertThat(result.bestScenarioIds())
                .containsExactly(2L);

        assertThat(result.scenarios())
                .hasSize(2);
    }

    @Test
    void returnsNoBestWhenAllScenariosAreUnscored() {

        registerScenario(1L, null);
        registerScenario(2L, null);

        var result =
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L));

        assertThat(result.maxRiskReduction())
                .isNull();

        assertThat(result.bestScenarioIds())
                .isEmpty();
    }

    @Test
    void rejectsDuplicateScenarioIds() {

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 1L)))
                .isInstanceOf(CustomException.class);

        verifyNoInteractions(scenarioService);
    }

    @Test
    void rejectsTooFewScenarios() {

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L)))
                .isInstanceOf(CustomException.class);

        verifyNoInteractions(scenarioService);
    }

    @Test
    void rejectsTooManyScenarios() {

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(
                                1L,
                                2L,
                                3L,
                                4L,
                                5L,
                                6L)))
                .isInstanceOf(CustomException.class);

        verifyNoInteractions(scenarioService);
    }

    @Test
    void rejectsInvalidScenarioIds() {

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, -2L)))
                .isInstanceOf(CustomException.class);

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        Arrays.asList(1L, null)))
                .isInstanceOf(CustomException.class);

        verifyNoInteractions(scenarioService);
    }

    @Test
    void rejectsScenariosOutsideRequestedSnapshot() {

        registerScenario(1L, "10");

        when(scenarioService.find(
                VIEWER_ID,
                PROJECT_ID,
                SNAPSHOT_ID,
                2L))
                .thenThrow(
                        new CustomException(
                                ErrorCode.RISK_SCENARIO_NOT_FOUND));

        assertThatThrownBy(() ->
                comparisonService.compare(
                        VIEWER_ID,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        List.of(1L, 2L)))
                .isInstanceOf(CustomException.class);

        verify(scenarioService).find(
                VIEWER_ID,
                PROJECT_ID,
                SNAPSHOT_ID,
                2L);
    }

    private void registerScenario(
            final Long scenarioId,
            final String reduction) {

        final SimulationView simulation =
                mock(SimulationView.class);

        when(simulation.riskReduction())
                .thenReturn(
                        reduction == null
                                ? null
                                : new BigDecimal(reduction));

        final ScenarioView scenario =
                new ScenarioView(
                        scenarioId,
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        "시나리오 " + scenarioId,
                        VIEWER_ID,
                        Instant.parse("2026-12-10T03:00:00Z"),
                        simulation);

        when(scenarioService.find(
                VIEWER_ID,
                PROJECT_ID,
                SNAPSHOT_ID,
                scenarioId))
                .thenReturn(scenario);
    }
}