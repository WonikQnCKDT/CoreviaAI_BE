package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.*;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationCandidateGenerator;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

class RiskMitigationCombinationTest {
    private static LocalDate day(int n) { return LocalDate.of(2026, 12, n); }
    private static TaskInput job(long id, long person, int start, int end, String md, int progress) {
        return new TaskInput(id, 4, Set.of(person), day(start), day(end), new BigDecimal(md), progress, false);
    }

    @Test
    void combinationsReplayAndDoNotAddIndependentScores() {
        var jobs = List.of(job(19,21,7,11,"5",20), job(20,22,14,15,"3",0), job(21,22,17,17,"1",0),
                job(22,22,18,18,"1",0), job(23,21,14,18,"3",0), job(24,20,7,8,"2",50),
                job(25,23,7,16,"8",0));
        var input = new RiskInput(4,day(18),day(9),jobs,jobs,
                List.of(new DependencyInput(19,20),new DependencyInput(20,21),new DependencyInput(21,22)),
                List.of(new MilestoneInput(1,day(17),Set.of(21L)),new MilestoneInput(2,day(18),Set.of(22L))),
                new ApprovedPlan(1,day(18),7,4,2),new RiskAnalysisPeriod(day(10),day(16)));
        var ranks = RiskMitigationCandidateGenerator.generate(input).recommendations();
        var actors = Map.of(20L,ProjectActor.PM,21L,ProjectActor.DEVELOPER,
                22L,ProjectActor.DEVELOPER,23L,ProjectActor.BUSINESS_OWNER);
        var search = RiskMitigationCombination.search(input,ranks,actors);
        assertThat(search.evaluatedCount()).isBetween(1,24);
        assertThat(search.options()).isNotEmpty();
        for (var option : search.options()) {
            var replay = RiskSimulationEngine.evaluate(input,option.changes());
            assertThat(option.exactRiskReduction()).isEqualByComparingTo(replay.riskReduction());
            assertThat(option.candidateIds()).hasSize(2);
            assertThat(option.changes().stream().map(c -> c.taskId()).distinct().count()).isEqualTo(2);
            assertThat(option.after().projectDelayDays()).isEqualTo(replay.after().projectDelayDays());
            assertThat(option.exactRiskReduction()).isPositive();
        }
        assertThat(RiskMitigationCombination.search(input,ranks,Map.of()).evaluatedCount()).isZero();
        assertThat(RiskMitigationCombination.search(input,ranks,Map.of()).options()).isEmpty();
    }
}
