package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationCandidateGenerator.Diagnostics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/**
 * 기존 추천 순위의 표시용 그룹 및 정량 근거. 원본 업무를 수정하지 않는다.
 * 공수/부하율은 분석 당시 입력의 시뮬레이션 값, 액터는 현재 프로젝트 멤버 값이다.
 * 기술 역량, 실시간 가용 여부 및 인수인계 가능성은 확정하지 않는다.
 */
public record RiskMitigationDecisionSupport(
        String actorSource,
        boolean skillVerified,
        List<TaskGroup> taskGroups,
        List<TaskEvidence> reviewTasks, RiskMitigationCombination.Search combinationSearch,
        Diagnostics diagnostics, List<DependencyEvidence> dependencyLinks) {

    public RiskMitigationDecisionSupport {
        dependencyLinks = dependencyLinks == null ? List.of() : List.copyOf(dependencyLinks);
    }

    // Compatibility with existing fixtures/callers.
    public RiskMitigationDecisionSupport(String actorSource, boolean skillVerified,
            List<TaskGroup> taskGroups, List<TaskEvidence> reviewTasks,
            RiskMitigationCombination.Search combinationSearch, Diagnostics diagnostics) {
        this(actorSource, skillVerified, taskGroups, reviewTasks, combinationSearch, diagnostics, List.of());
    }

    /** Snapshot-local FINISH_TO_START graph. I05 belongs to the successor as a whole,
     * not a delay amount attributable to an individual edge. */
    public record DependencyEvidence(long predecessorId, long successorId,
            int predecessorExpectedDelayWorkdays, int successorExpectedDelayWorkdays,
            int successorInboundDelayWorkdays, int successorOwnAdditionalDelayWorkdays) {}

    public static RiskMitigationDecisionSupport empty() {
        return new RiskMitigationDecisionSupport("CURRENT_PROJECT_MEMBERS", false, List.of(), List.of(), RiskMitigationCombination.Search.empty(), Diagnostics.empty());
    }

    public enum ActorMatch {
        SAME_ACTOR, DIFFERENT_ACTOR, UNKNOWN
    }

    public enum Effect {
        PROJECT_DELAY_REDUCED, OVERLOADED_COUNT_REDUCED, DELAY_OCCURRED_COUNT_REDUCED,
        DELAY_RISK_COUNT_REDUCED, PROGRESS_BEHIND_COUNT_REDUCED,
        AFFECTED_MILESTONE_COUNT_REDUCED, AFFECTED_SUCCESSOR_COUNT_REDUCED,
        HIGHEST_KNOWN_LOAD_REDUCED, TOTAL_EXCESS_MD_REDUCED
    }

    public enum Increase {
        PROJECT_DELAY_DAYS_INCREASED, DELAY_OCCURRED_COUNT_INCREASED, DELAY_RISK_COUNT_INCREASED,
        PROGRESS_BEHIND_COUNT_INCREASED, OVERLOADED_COUNT_INCREASED,
        AFFECTED_MILESTONE_COUNT_INCREASED, AFFECTED_SUCCESSOR_COUNT_INCREASED
    }

    public record WorkloadSummary(BigDecimal highestKnownLoadPct, BigDecimal totalPositiveExcessMd) {}

    public record AffectedPerson(long userId, ProjectActor currentActor, boolean currentProjectMember,
                                 Load beforeLoad, Load afterLoad) {}

    public record Assignee(long userId, ProjectActor currentActor, boolean currentProjectMember) {}

    public record TaskEvidence(
            long taskId, DelayJudgment delayJudgment, ImpactStatus impactStatus,
            BigDecimal remainingMd, BigDecimal shortageMd, BigDecimal progressGapPercentPoints,
            int overdueWorkdays, int ownAdditionalDelayWorkdays, int affectedSuccessors,
            int affectedMilestones, int projectEndOverrunWorkdays,
            boolean assigneeOverloaded, List<Assignee> originalAssignees, int expectedDelayWorkdays) {}

    public enum CapacityStatus { AVAILABLE, EXHAUSTED, OVERLOADED, UNKNOWN }

    public record Load(BigDecimal requiredMd, BigDecimal availableMd, BigDecimal excessMd,
                       BigDecimal loadPct, OverloadJudge.Judgment judgment, CapacityStatus capacityStatus) {
        public Load(BigDecimal requiredMd, BigDecimal availableMd, BigDecimal excessMd,
                BigDecimal loadPct, OverloadJudge.Judgment judgment) {
            this(requiredMd, availableMd, excessMd, loadPct, judgment,
                    capacity(excessMd, availableMd, judgment));
        }
    }

    static CapacityStatus capacity(BigDecimal excessMd, BigDecimal availableMd, OverloadJudge.Judgment judgment) {
        if (judgment == OverloadJudge.Judgment.OVERLOAD_RISK
                || (excessMd != null && excessMd.signum() > 0)) return CapacityStatus.OVERLOADED;
        if (excessMd == null || availableMd == null || judgment == null) return CapacityStatus.UNKNOWN;
        return excessMd.signum() == 0 || availableMd.signum() == 0
                ? CapacityStatus.EXHAUSTED : CapacityStatus.AVAILABLE;
    }

    public record PersonnelEvidence(
            long taskId, long userId, ChangeType changeType, ProjectActor currentActor,
            boolean currentProjectMember, ActorMatch actorMatch,
            BigDecimal supportMd, Load beforeLoad, Load afterLoad) {}

    public record RiskCounts(int projectDelayDays, int delayedCount, int delayRiskCount,
                             int progressBehindCount, int overloadedCount,
                             Integer affectedMilestones, Integer affectedSuccessors) {
        static RiskCounts from(RiskSimulationService.AnalysisSide side) {
            return new RiskCounts(side.projectDelayDays(), side.delayedCount(), side.delayRiskCount(),
                    side.progressBehindCount(), side.overloadedCount(), side.affectedMilestones(),
                    side.affectedSuccessors());
        }
    }

    private record PersonnelKey(long taskId, long userId, ChangeType type) {}

    /** candidateId references the unchanged flat recommendations array. */
    public record Alternative(String candidateId, int originalPriority,
                              RiskCounts before, RiskCounts after, List<Effect> effects,
                              List<Increase> countIncreases,
                              WorkloadSummary beforeWorkload, WorkloadSummary afterWorkload,
                              List<PersonnelEvidence> personnel, List<AffectedPerson> affectedPeople,
                              boolean currentMembersConfirmed) {}

    /** Multi-task candidates, if introduced later, retain their own distinct group. */
    public record TaskGroup(int priority, List<Long> taskIds, List<TaskEvidence> tasks,
                            List<Alternative> alternatives) {}

    static RiskMitigationDecisionSupport build(
            RiskInput input, RiskResult base,
            List<RankedResponse> ranked, Map<Long, ProjectActor> actors,
            RiskSimulationService simulations, Diagnostics diagnostics) {

        Map<Long, TaskInput> inputs = input.projectTasks().stream()
                .collect(Collectors.toMap(TaskInput::id, task -> task));
        Map<Long, TaskRiskResult> results = base.tasks().stream()
                .collect(Collectors.toMap(TaskRiskResult::taskId, task -> task));
        Map<Long, PersonLoadResult> loads = indexLoads(base);
        Map<List<Long>, List<Alternative>> grouped = new LinkedHashMap<>();
        Set<Long> covered = new java.util.HashSet<>();

        // Existing ordering is authoritative: first alternative in each group is the best
        // returned independent option. Only the bounded returned candidates are replayed.
        for (RankedResponse item : ranked) {
            var assessment = item.assessment();
            var changes = assessment.candidate().changes();
            var ids = changes.stream().map(change -> change.taskId())
                    .filter(java.util.Objects::nonNull).distinct().sorted().toList();
            var evaluation = simulations.evaluate(input, changes);
            var first = RiskSimulationService.AnalysisSide.from(evaluation.before());
            var last = RiskSimulationService.AnalysisSide.from(evaluation.after());
            if (!java.util.Objects.equals(first.riskScore(), assessment.displayBeforeScore())
                    || !java.util.Objects.equals(last.riskScore(), assessment.displayAfterScore())
                    || evaluation.riskReduction() == null || assessment.riskReduction() == null
                    || evaluation.riskReduction().compareTo(assessment.riskReduction()) != 0) {
                throw new IllegalStateException("추천 결과와 재현된 시뮬레이션 결과가 일치하지 않습니다.");
            }

            Map<Long, PersonLoadResult> afterLoads = indexLoads(evaluation.after());
            Map<PersonnelKey, PersonnelEvidence> personnelByKey = new LinkedHashMap<>();
            for (var change : changes) {
                if ((change.type() != ChangeType.SUPPORT && change.type() != ChangeType.ASSIGNEES)
                        || change.assigneeIds() == null || change.taskId() == null) {
                    continue;
                }
                var original = inputs.get(change.taskId());
                for (Long id : change.assigneeIds().stream().sorted().toList()) {
                    var key = new PersonnelKey(change.taskId(), id, change.type());
                    var person = new PersonnelEvidence(change.taskId(), id, change.type(), actors.get(id),
                            actors.containsKey(id), match(original, id, actors),
                            change.type() == ChangeType.SUPPORT ? change.estimatedMd() : null,
                            load(loads.get(id)), load(afterLoads.get(id)));
                    // A daily plan may use the same person on several days.
                    // Report the aggregate MD once; individual dates remain in candidate.changes.
                    personnelByKey.merge(key, person, (a, b) -> new PersonnelEvidence(
                            a.taskId(), a.userId(), a.changeType(), a.currentActor(),
                            a.currentProjectMember(), a.actorMatch(),
                            a.changeType() == ChangeType.SUPPORT ? a.supportMd().add(b.supportMd()) : null,
                            a.beforeLoad(), a.afterLoad()));
                }
            }
            List<PersonnelEvidence> people = List.copyOf(personnelByKey.values());
            RiskCounts before = RiskCounts.from(first);
            RiskCounts after = RiskCounts.from(last);
            var workloadBefore = workload(loads);
            var workloadAfter = workload(afterLoads);
            var allEffects = new ArrayList<>(effects(before, after));
            if (less(workloadAfter.highestKnownLoadPct(), workloadBefore.highestKnownLoadPct())) {
                allEffects.add(Effect.HIGHEST_KNOWN_LOAD_REDUCED);
            }
            if (less(workloadAfter.totalPositiveExcessMd(), workloadBefore.totalPositiveExcessMd())) {
                allEffects.add(Effect.TOTAL_EXCESS_MD_REDUCED);
            }
            // Current owners and proposed people, including the source owner of a reassignment.
            var affectedIds = new java.util.TreeSet<Long>();
            ids.stream().map(inputs::get).filter(java.util.Objects::nonNull)
                    .forEach(task -> affectedIds.addAll(task.assigneeIds()));
            people.forEach(person -> affectedIds.add(person.userId()));
            var affectedPeople = affectedIds.stream()
                    .map(id -> new AffectedPerson(id, actors.get(id), actors.containsKey(id),
                            load(loads.get(id)), load(afterLoads.get(id))))
                    .toList();
            var alternative = new Alternative(assessment.candidate().candidateId(), item.priority(),
                    before, after, List.copyOf(allEffects), increases(before, after),
                    workloadBefore, workloadAfter, List.copyOf(people), affectedPeople,
                    people.stream().allMatch(PersonnelEvidence::currentProjectMember));
            grouped.computeIfAbsent(ids, ignored -> new ArrayList<>()).add(alternative);
            covered.addAll(ids);
        }

        var groups = new ArrayList<TaskGroup>();
        for (var entry : grouped.entrySet()) {
            var evidence = entry.getKey().stream().filter(results::containsKey)
                    .map(id -> evidence(results.get(id), inputs.get(id), loads, actors)).toList();
            groups.add(new TaskGroup(groups.size() + 1, entry.getKey(),
                    evidence, List.copyOf(entry.getValue())));
        }

        // Not recommended != safe. Include risk signals with no returned quantified alternative.
        var review = base.tasks().stream()
                .filter(task -> !covered.contains(task.taskId()))
                .filter(task -> task.delayJudgment() != DelayJudgment.COMPLETED)
                .filter(task -> task.delayJudgment() != DelayJudgment.NORMAL
                        || task.impactStatus() != ImpactStatus.NONE
                        || task.impact().i03() > 0
                        || overloaded(inputs.get(task.taskId()), loads))
                .sorted(Comparator.comparingInt((TaskRiskResult task) -> switch (task.impactStatus()) {
                    case PROJECT_END -> 0;
                    case MILESTONE -> 1;
                    case SUCCESSOR -> 2;
                    case NONE -> 3;
                }).thenComparing(Comparator.comparingInt((TaskRiskResult task) -> task.impact().i14()).reversed())
                        .thenComparingInt(task -> switch (task.delayJudgment()) {
                            case DELAY_OCCURRED -> 0;
                            case DELAY_RISK -> 1;
                            case PROGRESS_BEHIND -> 2;
                            default -> 3;
                        }).thenComparingLong(TaskRiskResult::taskId))
                .map(task -> evidence(task, inputs.get(task.taskId()), loads, actors))
                .toList();

        return new RiskMitigationDecisionSupport("CURRENT_PROJECT_MEMBERS", false,
                List.copyOf(groups), review, RiskMitigationCombination.search(input, ranked, actors), diagnostics,
                dependencyEvidence(input, base));
    }

    static List<DependencyEvidence> dependencyEvidence(RiskInput input, RiskResult base) {
        var allowed = input.projectTasks().stream().map(TaskInput::id).collect(Collectors.toSet());
        var results = base.tasks().stream().collect(Collectors.toMap(TaskRiskResult::taskId, t -> t));
        return input.dependencies().stream()
                .filter(link -> allowed.contains(link.predecessorId()) && allowed.contains(link.successorId()))
                .filter(link -> results.containsKey(link.predecessorId()) && results.containsKey(link.successorId()))
                .distinct().sorted(Comparator
                        .comparingLong(org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput::predecessorId)
                        .thenComparingLong(org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput::successorId))
                .map(link -> {
                    var predecessor = results.get(link.predecessorId()).impact();
                    var successor = results.get(link.successorId()).impact();
                    return new DependencyEvidence(link.predecessorId(), link.successorId(), predecessor.i03(),
                            successor.i03(), successor.i05Inbound(), successor.i14());
                }).toList();
    }

    static Map<Long, PersonLoadResult> indexLoads(RiskResult result) {
        return result.persons().stream().collect(Collectors.toMap(PersonLoadResult::personId, p -> p));
    }

    private static boolean overloaded(TaskInput task, Map<Long, PersonLoadResult> loads) {
        return task != null && task.assigneeIds().stream().map(loads::get)
                .anyMatch(p -> p != null && p.judgment() == OverloadJudge.Judgment.OVERLOAD_RISK);
    }

    private static TaskEvidence evidence(TaskRiskResult result, TaskInput task,
                                         Map<Long, PersonLoadResult> loads, Map<Long, ProjectActor> actors) {
        var assignees = task == null ? List.<Assignee>of() : task.assigneeIds().stream().sorted()
                .map(id -> new Assignee(id, actors.get(id), actors.containsKey(id))).toList();
        return new TaskEvidence(result.taskId(), result.delayJudgment(), result.impactStatus(),
                result.delay().d07(), result.delay().d09(), result.delay().d05(), result.delay().d11(),
                result.impact().i14(), result.impact().i06(), result.impact().i07(), result.impact().i12(),
                overloaded(task, loads), assignees, result.impact().i03());
    }

    static ActorMatch match(TaskInput original, long suggested, Map<Long, ProjectActor> actors) {
        var actor = actors.get(suggested);
        if (actor == null || original == null || original.assigneeIds().isEmpty()) {
            return ActorMatch.UNKNOWN;
        }
        if (original.assigneeIds().stream().anyMatch(id -> actor.equals(actors.get(id)))) {
            return ActorMatch.SAME_ACTOR;
        }
        return original.assigneeIds().stream().allMatch(id -> actors.get(id) != null)
                ? ActorMatch.DIFFERENT_ACTOR : ActorMatch.UNKNOWN;
    }

    static Load load(PersonLoadResult result) {
        return result == null ? null : new Load(result.w01(), result.w02(), result.w03(),
                result.w04(), result.judgment());
    }

    static List<Effect> effects(RiskCounts before, RiskCounts after) {
        var values = new ArrayList<Effect>();
        if (after.projectDelayDays() < before.projectDelayDays()) values.add(Effect.PROJECT_DELAY_REDUCED);
        if (after.overloadedCount() < before.overloadedCount()) values.add(Effect.OVERLOADED_COUNT_REDUCED);
        if (after.delayedCount() < before.delayedCount()) values.add(Effect.DELAY_OCCURRED_COUNT_REDUCED);
        if (after.delayRiskCount() < before.delayRiskCount()) values.add(Effect.DELAY_RISK_COUNT_REDUCED);
        if (after.progressBehindCount() < before.progressBehindCount()) values.add(Effect.PROGRESS_BEHIND_COUNT_REDUCED);
        if (decreased(before.affectedMilestones(), after.affectedMilestones())) values.add(Effect.AFFECTED_MILESTONE_COUNT_REDUCED);
        if (decreased(before.affectedSuccessors(), after.affectedSuccessors())) values.add(Effect.AFFECTED_SUCCESSOR_COUNT_REDUCED);
        return List.copyOf(values);
    }

    static WorkloadSummary workload(Map<Long, PersonLoadResult> loads) {
        var highest = loads.values().stream().map(PersonLoadResult::w04)
                .filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
        var excess = loads.values().stream().map(PersonLoadResult::w03)
                .filter(java.util.Objects::nonNull).filter(v -> v.signum() > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new WorkloadSummary(highest, excess);
    }

    private static boolean less(BigDecimal current, BigDecimal previous) {
        return current != null && previous != null && current.compareTo(previous) < 0;
    }

    static List<Increase> increases(RiskCounts before, RiskCounts after) {
        var values = new ArrayList<Increase>();
        if (after.projectDelayDays() > before.projectDelayDays()) values.add(Increase.PROJECT_DELAY_DAYS_INCREASED);
        if (after.delayedCount() > before.delayedCount()) values.add(Increase.DELAY_OCCURRED_COUNT_INCREASED);
        if (after.delayRiskCount() > before.delayRiskCount()) values.add(Increase.DELAY_RISK_COUNT_INCREASED);
        if (after.progressBehindCount() > before.progressBehindCount()) values.add(Increase.PROGRESS_BEHIND_COUNT_INCREASED);
        if (after.overloadedCount() > before.overloadedCount()) values.add(Increase.OVERLOADED_COUNT_INCREASED);
        if (decreased(after.affectedMilestones(), before.affectedMilestones())) values.add(Increase.AFFECTED_MILESTONE_COUNT_INCREASED);
        if (decreased(after.affectedSuccessors(), before.affectedSuccessors())) values.add(Increase.AFFECTED_SUCCESSOR_COUNT_INCREASED);
        return List.copyOf(values);
    }

    private static boolean decreased(Integer before, Integer after) {
        return before != null && after != null && after < before;
    }
}
