package org.wonik.coreviaai_be.domain.management.risk.engine.result;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.ImpactIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.WorkdayCalendar;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

/** 스냅샷에 함께 저장할 S1 산정 근거. 조회 시 최신 WBS로 다시 계산하지 않는다. */
public record RiskScoreBasis(
        String scoreVersion, String planVersion, LocalDate approvedEnd,
        int approvedTasks, int approvedAssignees, int approvedMilestones,
        int late, int atRisk, int behind, int overloaded, BigDecimal peakLoadPct,
        int overrunWorkdays, int lateMilestones, int affectedSuccessors,
        BigDecimal delayPoints, BigDecimal loadPoints, BigDecimal impactPoints) {

    public BigDecimal total() {
        return delayPoints.add(loadPoints).add(impactPoints);
    }

    public static RiskScoreBasis calculate(final RiskInput input, final ImpactIndicators.Summary impact,
            final List<TaskRiskResult> tasks, final List<PersonLoadResult> persons) {
        var plan = input.approvedPlan();
        if (plan == null || tasks.isEmpty() || persons.isEmpty()
                || persons.stream().anyMatch(p -> p.w04() == null)) {
            return null;
        }
        int late = count(tasks, DelayJudgment.DELAY_OCCURRED);
        int atRisk = count(tasks, DelayJudgment.DELAY_RISK);
        int behind = count(tasks, DelayJudgment.PROGRESS_BEHIND);
        int overloaded = (int) persons.stream()
                .filter(p -> p.judgment() == OverloadJudge.Judgment.OVERLOAD_RISK).count();
        BigDecimal peak = persons.stream().map(PersonLoadResult::w04)
                .max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        int overrun = WorkdayCalendar.countWorkdays(plan.plannedEnd().plusDays(1), impact.projectExpectedEnd());
        var score = RiskScoreCalculator.calculate(new RiskScoreCalculator.Input(
                plan.taskCount(), plan.assigneeCount(), plan.milestoneCount(),
                late, atRisk, behind, overloaded, peak, overrun,
                impact.lateMilestones(), impact.affectedSuccessors())).orElseThrow();
        return new RiskScoreBasis(RiskScoreCalculator.SCORE_VERSION, "V" + plan.version(), plan.plannedEnd(),
                plan.taskCount(), plan.assigneeCount(), plan.milestoneCount(), late, atRisk, behind,
                overloaded, peak, overrun, impact.lateMilestones(), impact.affectedSuccessors(),
                score.delayPoints(), score.loadPoints(), score.impactPoints());
    }

    private static int count(final List<TaskRiskResult> tasks, final DelayJudgment judgment) {
        return (int) tasks.stream().filter(t -> t.delayJudgment() == judgment).count();
    }
}
