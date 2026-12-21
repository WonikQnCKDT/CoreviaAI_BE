package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.AnalysisSide;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.SimulationView;

class RiskSimulationDisplayScoreTest {

    @Test
    void oldScenarioRepairsOnlyDisplayScoresWithoutChangingRawResult() {
        var old = new SimulationView(1L, 2L, null, null, null, "V1", "PDF01-2",
                List.of(), side(17, "17.4999999999999999999999999999999990"),
                side(7, "7"), new BigDecimal("10.5"), 10);
        var corrected = old.withConsistentDisplayScores();
        assertThat(corrected.before().riskScore()).isEqualTo(18);
        assertThat(corrected.after().riskScore()).isEqualTo(7);
        assertThat(corrected.displayRiskReduction()).isEqualTo(11);
        assertThat(corrected.riskReduction()).isEqualByComparingTo(old.riskReduction());
        assertThat(corrected.before().exactRiskScore()).isEqualTo(old.before().exactRiskScore());
        assertThat(old.before().riskScore()).isEqualTo(17);
        assertThat(corrected.withConsistentDisplayScores()).isSameAs(corrected);
    }

    private AnalysisSide side(int displayed, String exact) {
        return new AnalysisSide(displayed, new BigDecimal(exact), null, null,
                0, 0, 0, 0, 0, 0, 0, null, List.of(), List.of());
    }
}
