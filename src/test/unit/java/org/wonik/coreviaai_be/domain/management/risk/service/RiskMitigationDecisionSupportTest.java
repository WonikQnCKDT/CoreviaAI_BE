package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationDecisionSupport.ActorMatch;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationDecisionSupport.Effect;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationDecisionSupport.Increase;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationDecisionSupport.RiskCounts;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

class RiskMitigationDecisionSupportTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Test
    void actorComparisonIsAdvisoryAndMissingActorsAreNotDeclaredDifferent() {
        var original = new TaskInput(1, 2, Set.of(10L), DAY, DAY, BigDecimal.ONE, 0, false);
        var roles = Map.of(10L, ProjectActor.DEVELOPER, 11L, ProjectActor.DEVELOPER, 12L, ProjectActor.PM);
        assertThat(RiskMitigationDecisionSupport.match(original, 11, roles)).isEqualTo(ActorMatch.SAME_ACTOR);
        assertThat(RiskMitigationDecisionSupport.match(original, 12, roles)).isEqualTo(ActorMatch.DIFFERENT_ACTOR);
        assertThat(RiskMitigationDecisionSupport.match(original, 13, roles)).isEqualTo(ActorMatch.UNKNOWN);
        var multiple = new TaskInput(1, 2, Set.of(10L, 14L), DAY, DAY, BigDecimal.ONE, 0, false);
        assertThat(RiskMitigationDecisionSupport.match(multiple, 12, roles)).isEqualTo(ActorMatch.UNKNOWN);
        assertThat(RiskMitigationDecisionSupport.match(multiple, 11, roles)).isEqualTo(ActorMatch.SAME_ACTOR);
    }

    @Test
    void capacityIsAnAdvisoryClassificationNotAnOverloadRuleChange() {
        var normal = org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment.NORMAL;
        assertThat(RiskMitigationDecisionSupport.capacity(new BigDecimal("-1"), BigDecimal.ONE, normal).name()).isEqualTo("AVAILABLE");
        assertThat(RiskMitigationDecisionSupport.capacity(BigDecimal.ZERO, BigDecimal.ONE, normal).name()).isEqualTo("EXHAUSTED");
        assertThat(RiskMitigationDecisionSupport.capacity(BigDecimal.ONE, BigDecimal.ONE, normal).name()).isEqualTo("OVERLOADED");
        assertThat(RiskMitigationDecisionSupport.capacity(null, BigDecimal.ONE, normal).name()).isEqualTo("UNKNOWN");
    }

    @Test
    void onlyActualCountReductionsAreClaimedAndUnknownIsNotZero() {
        var before = new RiskCounts(2, 1, 2, 0, 2, null, 3);
        var after = new RiskCounts(1, 1, 3, 0, 1, 0, 1);
        assertThat(RiskMitigationDecisionSupport.effects(before, after)).containsExactly(
                Effect.PROJECT_DELAY_REDUCED, Effect.OVERLOADED_COUNT_REDUCED,
                Effect.AFFECTED_SUCCESSOR_COUNT_REDUCED);
        assertThat(RiskMitigationDecisionSupport.increases(before, after))
                .containsExactly(Increase.DELAY_RISK_COUNT_INCREASED);
    }
}
