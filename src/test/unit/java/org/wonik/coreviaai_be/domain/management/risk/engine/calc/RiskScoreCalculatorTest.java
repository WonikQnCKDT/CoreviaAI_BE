package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RiskScoreCalculatorTest {

    @Test
    void sampleMatchesRiskPrototype() {
        var score = score(7, 4, 2, 1, 1, 1, 1, "116", 1, 2, 3);
        assertThat(score.delayPoints().setScale(6, java.math.RoundingMode.HALF_UP)).isEqualByComparingTo("8.571429");
        assertThat(score.loadPoints()).isEqualByComparingTo("6.95");
        assertThat(score.total().setScale(6, java.math.RoundingMode.HALF_UP))
                .isEqualByComparingTo("39.807143");
        assertThat(score.displayScore()).isEqualTo(40);
    }

    @Test
    void normalAndCapacityExactlyFullScoreZero() {
        assertThat(score(7, 4, 2, 0, 0, 0, 0, "100", 0, 0, 0).displayScore()).isZero();
    }

    @Test
    void threeOverloadedPeopleAreProportionalToApprovedAssignees() {
        var score = score(7, 4, 2, 0, 0, 0, 3, "116", 0, 0, 0);
        assertThat(score.loadPoints()).isEqualByComparingTo("14.45");
    }

    @Test
    void addedWorkAndExcessValuesAreCappedByCategory() {
        var score = score(7, 4, 2, 10, 4, 3, 6, "220", 9, 4, 12);
        assertThat(score.delayPoints()).isEqualByComparingTo("30");
        assertThat(score.loadPoints()).isEqualByComparingTo("25");
        assertThat(score.impactPoints()).isEqualByComparingTo("45");
        assertThat(score.displayScore()).isEqualTo(100);
    }

    @Test
    void projectDeadlineUsesWorkdaySteps() {
        int[] expected = {0, 10, 15, 20, 25, 25};
        for (int days = 0; days < expected.length; days++) {
            assertThat(score(7, 4, 2, 0, 0, 0, 0, "100", days, 0, 0).displayScore())
                    .isEqualTo(expected[days]);
        }
    }

    @Test
    void missingBaselineCountsDoNotBecomeZeroScore() {
        assertThat(RiskScoreCalculator.calculate(input(0, 4, 2, 0, 0, 0, 0, "0", 0, 0, 0))).isEmpty();
        assertThat(RiskScoreCalculator.calculate(input(7, 0, 2, 0, 0, 0, 0, "0", 0, 0, 0))).isEmpty();
    }

    @Test
    void noApprovedMilestoneHasNoMilestonePoints() {
        assertThat(score(7, 4, 0, 0, 0, 0, 0, "100", 1, 0, 0).displayScore()).isEqualTo(10);
    }

    @Test
    void rejectsNegativeInput() {
        assertThatThrownBy(() -> input(7, 4, 2, -1, 0, 0, 0, "100", 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fractionalHalfPointUsesTheSameDisplayAsTheStoredScore() {
        var result = score(3, 2, 0, 0, 1, 0, 1, "115", 0, 0, 0);
        assertThat(result.displayScore()).isEqualTo(18);
        assertThat(RiskScoreCalculator.storageScore(result.total())).isEqualByComparingTo("17.5");
        assertThat(RiskScoreCalculator.displayScore(result.total())).isEqualTo(
                RiskScoreCalculator.displayScore(RiskScoreCalculator.storageScore(result.total())));
        assertThat(RiskScoreCalculator.displayScore(new BigDecimal("17.49"))).isEqualTo(17);
        assertThat(RiskScoreCalculator.displayScore(new BigDecimal("17.5"))).isEqualTo(18);
        assertThat(RiskScoreCalculator.displayScore(new BigDecimal("17.51"))).isEqualTo(18);
        assertThat(RiskScoreCalculator.displayScore(new BigDecimal("17.4999999999999999999999999999999990")))
                .isEqualTo(18);
        assertThat(RiskScoreCalculator.displayScore(null)).isNull();
    }

    private static RiskScoreCalculator.Score score(int n, int p, int m, int late, int risk,
            int behind, int overloaded, String peak, int days, int milestones, int successors) {
        return RiskScoreCalculator.calculate(input(n, p, m, late, risk, behind, overloaded,
                peak, days, milestones, successors)).orElseThrow();
    }

    private static RiskScoreCalculator.Input input(int n, int p, int m, int late, int risk,
            int behind, int overloaded, String peak, int days, int milestones, int successors) {
        return new RiskScoreCalculator.Input(n, p, m, late, risk, behind, overloaded,
                new BigDecimal(peak), days, milestones, successors);
    }
}
