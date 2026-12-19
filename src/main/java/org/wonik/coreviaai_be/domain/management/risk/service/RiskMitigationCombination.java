package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/** Bounded pair search using the authoritative simulation engine, not additive score estimates. */
public final class RiskMitigationCombination {
    private static final int MAX_PAIRS = 24;
    private RiskMitigationCombination() {}

    public enum Objective { SCORE_REDUCTION, SCHEDULE, WORKLOAD }

    public record Option(String combinationId, List<String> candidateIds, List<Objective> objectives,
            List<Change> changes, Integer beforeScore, Integer afterScore,
            BigDecimal exactRiskReduction, int displayRiskReduction,
            LocalDate expectedEnd, RiskMitigationDecisionSupport.RiskCounts after,
            RiskMitigationDecisionSupport.WorkloadSummary afterWorkload,
            List<RiskMitigationDecisionSupport.AffectedPerson> affectedPeople,
            List<Long> capacityExhaustedUserIds, List<Long> roleConfirmationUserIds) {}

    public record Search(int evaluatedCount, int rejectedCount, boolean searchLimited, List<Option> options) {
        static Search empty() { return new Search(0, 0, false, List.of()); }
    }

    static Search search(RiskInput input, List<RankedResponse> ranked, Map<Long, ProjectActor> actors) {
        List<Option> valid = new ArrayList<>();
        int evaluated = 0, rejected = 0;
        boolean limited = false;
        var taskInputs = input.projectTasks().stream().collect(Collectors.toMap(t -> t.id(), t -> t));
        // Deterministic order follows the existing single-option ranks. Do not combine two alternatives
        // for the same task. Restrict to real personnel changes with current project membership.
        outer: for (int i = 0; i < ranked.size(); i++) {
            for (int j = i + 1; j < ranked.size(); j++) {
                var a = ranked.get(i).assessment();
                var b = ranked.get(j).assessment();
                var first = a.candidate().changes();
                var second = b.candidate().changes();
                if (!eligible(first, actors) || !eligible(second, actors)) continue;
                Set<Long> ids = first.stream().map(Change::taskId).collect(Collectors.toSet());
                if (second.stream().anyMatch(c -> ids.contains(c.taskId()))) continue;
                if (evaluated == MAX_PAIRS) { limited = true; break outer; }
                evaluated++;
                List<Change> changes = new ArrayList<>(first);
                changes.addAll(second);
                // The existing engine validates joint support allocation and schedule feasibility.
                final RiskSimulationEngine.Evaluation evaluation;
                try {
                    evaluation = RiskSimulationEngine.evaluate(input, changes);
                } catch (IllegalArgumentException ex) {
                    rejected++;
                    continue;
                } catch (IllegalStateException ex) {
                    if (ex.getMessage() == null || !ex.getMessage().contains("순환")) throw ex;
                    rejected++;
                    continue;
                }
                var reduction = evaluation.riskReduction();
                if (reduction == null || reduction.signum() <= 0
                        || reduction.compareTo(a.riskReduction()) <= 0
                        || reduction.compareTo(b.riskReduction()) <= 0) continue;
                var before = RiskSimulationService.AnalysisSide.from(evaluation.before());
                var after = RiskSimulationService.AnalysisSide.from(evaluation.after());
                // Do not promote a combination that worsens project end delay or overloaded headcount.
                if (after.projectDelayDays() > before.projectDelayDays()
                        || after.overloadedCount() > before.overloadedCount()
                        || org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationCandidateGenerator
                                .introducesOverload(evaluation.before(), evaluation.after())) continue;
                var beforeLoads = RiskMitigationDecisionSupport.indexLoads(evaluation.before());
                var afterLoads = RiskMitigationDecisionSupport.indexLoads(evaluation.after());
                // A smaller aggregate score must not conceal an overloaded recipient.
                if (changes.stream().flatMap(c -> c.assigneeIds().stream())
                        .anyMatch(id -> afterLoads.get(id) == null
                                || RiskMitigationDecisionSupport.load(afterLoads.get(id)).capacityStatus()
                                    == RiskMitigationDecisionSupport.CapacityStatus.OVERLOADED
                                || RiskMitigationDecisionSupport.load(afterLoads.get(id)).capacityStatus()
                                    == RiskMitigationDecisionSupport.CapacityStatus.UNKNOWN)) continue;
                var affected = new java.util.TreeSet<Long>();
                var roleCheck = new java.util.TreeSet<Long>();
                for (var change : changes) {
                    var task = taskInputs.get(change.taskId());
                    if (task != null) affected.addAll(task.assigneeIds());
                    affected.addAll(change.assigneeIds());
                    for (Long id : change.assigneeIds()) {
                        if (RiskMitigationDecisionSupport.match(task, id, actors)
                                != RiskMitigationDecisionSupport.ActorMatch.SAME_ACTOR) roleCheck.add(id);
                    }
                }
                var people = affected.stream().map(id -> new RiskMitigationDecisionSupport.AffectedPerson(
                        id, actors.get(id), actors.containsKey(id),
                        RiskMitigationDecisionSupport.load(beforeLoads.get(id)),
                        RiskMitigationDecisionSupport.load(afterLoads.get(id)))).toList();
                var exhausted = people.stream().filter(p -> p.afterLoad() != null
                        && p.afterLoad().capacityStatus() == RiskMitigationDecisionSupport.CapacityStatus.EXHAUSTED)
                        .map(RiskMitigationDecisionSupport.AffectedPerson::userId).toList();
                var candidateIds = List.of(a.candidate().candidateId(), b.candidate().candidateId());
                valid.add(new Option(String.join("+", candidateIds), candidateIds, List.of(), List.copyOf(changes),
                        before.riskScore(), after.riskScore(), reduction, before.riskScore() - after.riskScore(),
                        after.projectExpectedEnd(), RiskMitigationDecisionSupport.RiskCounts.from(after),
                        RiskMitigationDecisionSupport.workload(afterLoads), people, exhausted, List.copyOf(roleCheck)));
            }
        }
        // Return up to three distinct options. The same option may win multiple objectives.
        Map<String, List<Objective>> objectives = new LinkedHashMap<>();
        Map<String, Option> selected = new LinkedHashMap<>();
        Comparator<Option> score = Comparator.comparing(Option::exactRiskReduction).reversed()
                .thenComparing(Option::combinationId);
        Comparator<Option> schedule = Comparator.comparingInt((Option o) -> o.after().projectDelayDays())
                .thenComparing(Option::expectedEnd, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(score);
        Comparator<Option> workload = Comparator.comparingInt((Option o) -> o.after().overloadedCount())
                .thenComparing(o -> o.afterWorkload().highestKnownLoadPct(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(o -> o.afterWorkload().totalPositiveExcessMd()).thenComparing(score);
        select(valid, score, Objective.SCORE_REDUCTION, selected, objectives);
        select(valid, schedule, Objective.SCHEDULE, selected, objectives);
        select(valid, workload, Objective.WORKLOAD, selected, objectives);
        var options = selected.values().stream().map(o -> new Option(o.combinationId(), o.candidateIds(),
                List.copyOf(objectives.get(o.combinationId())), o.changes(), o.beforeScore(), o.afterScore(),
                o.exactRiskReduction(), o.displayRiskReduction(), o.expectedEnd(), o.after(), o.afterWorkload(),
                o.affectedPeople(), o.capacityExhaustedUserIds(), o.roleConfirmationUserIds())).toList();
        return new Search(evaluated, rejected, limited, options);
    }

    private static boolean eligible(List<Change> changes, Map<Long, ProjectActor> actors) {
        return !changes.isEmpty() && changes.stream().allMatch(c ->
                (c.type() == ChangeType.SUPPORT || c.type() == ChangeType.ASSIGNEES)
                && c.taskId() != null && c.assigneeIds() != null && !c.assigneeIds().isEmpty()
                && c.assigneeIds().stream().allMatch(actors::containsKey));
    }

    private static void select(List<Option> valid, Comparator<Option> comparator, Objective objective,
            Map<String, Option> selected, Map<String, List<Objective>> objectives) {
        valid.stream().min(comparator).ifPresent(o -> {
            selected.putIfAbsent(o.combinationId(), o);
            objectives.computeIfAbsent(o.combinationId(), id -> new ArrayList<>()).add(objective);
        });
    }
}
