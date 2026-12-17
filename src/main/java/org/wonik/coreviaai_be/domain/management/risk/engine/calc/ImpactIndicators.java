package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.wonik.coreviaai_be.domain.management.risk.engine.graph.TopologicalSorter;
import org.wonik.coreviaai_be.domain.management.risk.engine.graph.TopologicalSorter.Edge;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSupportPlan;

/**
 * 일정 영향도 지표 계산.
 *
 * 선후행 관계와 담당자 업무 순서를 고려해
 * 예상 완료일 및 프로젝트 파급효과를 분석한다.
 */
public final class ImpactIndicators {

    private ImpactIndicators() {
    }

    public record ImpactValues(
            int i01,
            LocalDate i02,
            int i03,
            int i05Inbound,
            int i06,
            int i07,
            int i12,
            int i14) {
    }

    public record Summary(
            Map<Long, ImpactValues> byTask,
            LocalDate projectExpectedEnd,
            int projectDelayDays,
            int affectedSuccessors,
            int lateMilestones) {

        public Summary(
                Map<Long, ImpactValues> byTask,
                LocalDate projectExpectedEnd,
                int projectDelayDays) {

            this(
                    byTask,
                    projectExpectedEnd,
                    projectDelayDays,
                    0,
                    0);
        }
    }

    /**
     * 기존 일반 일정 영향도 계산.
     */
    public static Summary compute(
            final RiskInput input,
            final Map<Long, DelayValues> delays) {

        return compute(
                input,
                delays,
                RiskSupportPlan.empty());
    }

    /**
     * 가상 지원 공수를 반영한 일정 영향도 계산.
     */
    public static Summary compute(
            final RiskInput input,
            final Map<Long, DelayValues> delays,
            final RiskSupportPlan support) {

        Map<Long, TaskInput> tasks =
                new LinkedHashMap<>();

        for (TaskInput task : input.projectTasks()) {

            tasks.put(task.id(), task);
        }

        if (tasks.isEmpty()) {

            return new Summary(
                    Map.of(),
                    input.projectPlannedEnd(),
                    0);
        }

        Map<Long, List<Long>> depSucc =
                new HashMap<>();

        Map<Long, List<Long>> depPred =
                new HashMap<>();

        for (Long id : tasks.keySet()) {

            depSucc.put(id, new ArrayList<>());

            depPred.put(id, new ArrayList<>());
        }

        List<DependencyInput> relations =
                new ArrayList<>();

        List<Edge> edges =
                new ArrayList<>();

        /*
         * 명시적인 업무 선후행 관계.
         */
        for (DependencyInput dep : input.dependencies()) {

            if (!tasks.containsKey(dep.predecessorId())
                    || !tasks.containsKey(
                            dep.successorId())) {

                continue;
            }

            relations.add(dep);

            depSucc.get(dep.predecessorId())
                    .add(dep.successorId());

            depPred.get(dep.successorId())
                    .add(dep.predecessorId());

            edges.add(
                    new Edge(
                            dep.predecessorId(),
                            dep.successorId()));
        }

        /*
         * 같은 담당자의 업무 실행 순서.
         */
        Map<Long, List<TaskInput>> byAssignee =
                new HashMap<>();

        for (TaskInput task : tasks.values()) {

            for (Long assigneeId : task.assigneeIds()) {

                byAssignee.computeIfAbsent(
                                assigneeId,
                                key -> new ArrayList<>())
                        .add(task);
            }
        }

        Map<Long, Set<Long>> personPrevs =
                new HashMap<>();

        for (List<TaskInput> list : byAssignee.values()) {

            list.sort((a, b) ->
                    a.startDate().equals(b.startDate())

                            ? Long.compare(
                                    a.id(),
                                    b.id())

                            : a.startDate().compareTo(
                                    b.startDate()));

            for (int i = 1; i < list.size(); i++) {

                personPrevs.computeIfAbsent(
                                list.get(i).id(),
                                key -> new HashSet<>())
                        .add(list.get(i - 1).id());

                edges.add(
                        new Edge(
                                list.get(i - 1).id(),
                                list.get(i).id()));
            }
        }

        List<Long> order =
                TopologicalSorter.sort(
                        tasks.keySet(),
                        edges);

        Map<Long, LocalDate> finish =
                new HashMap<>();

        Map<Long, LocalDate> primaryFinish =
                new HashMap<>();

        Map<Long, LocalDate> startDates =
                new HashMap<>();

        Map<Long, Integer> i01Map =
                new HashMap<>();

        Map<Long, Integer> i03Map =
                new HashMap<>();

        LocalDate base =
                input.baseDate();

        /*
         * 예상 시작 및 완료일 계산.
         */
        for (Long id : order) {

            TaskInput task =
                    tasks.get(id);

            int i01 =
                    remainingDays(delays.get(id));

            LocalDate candidate =
                    maxDate(
                            base.plusDays(1),
                            task.startDate());

            for (Long pred : depPred.get(id)) {

                candidate =
                        maxDate(
                                candidate,
                                finish.get(pred)
                                        .plusDays(1));
            }

            for (Long prev : personPrevs.getOrDefault(
                    id,
                    Set.of())) {

                candidate =
                        maxDate(
                                candidate,
                                finish.get(prev)
                                        .plusDays(1));
            }

            LocalDate start =
                    WorkdayCalendar.nextWorkdayOnOrAfter(
                            candidate);

            startDates.put(id, start);

            LocalDate expectedFinish;

            /*
             * 지원 공수가 있는 경우에만
             * 지원 담당자의 예상 완료일을 반영한다.
             */
            if (support.supportMdForTask(id).signum() > 0) {

                var forecast =
                        support.forecast(
                                task,
                                start,
                                base);

                expectedFinish =
                        forecast.expectedEnd();

                i01 =
                        forecast.expectedWorkdays();

                primaryFinish.put(
                        id,
                        forecast.primaryExpectedEnd());

            } else {

                expectedFinish =
                        i01 == 0
                                ? base
                                : WorkdayCalendar.nthWorkdayFrom(
                                        start,
                                        i01);

                primaryFinish.put(
                        id,
                        expectedFinish);
            }

            i01Map.put(id, i01);

            finish.put(id, expectedFinish);

            int i03 =
                    expectedFinish.isAfter(task.endDate())

                            ? WorkdayCalendar.countWorkdays(
                                    task.endDate().plusDays(1),
                                    expectedFinish)

                            : 0;

            i03Map.put(id, i03);
        }

        /*
         * 지원 담당자의 예상 실제 작업일과
         * 지원 계획이 충돌하는 경우를 검증한다.
         */
        validateSupportSchedule(
                support,
                tasks,
                startDates,
                primaryFinish);

        /*
         * 프로젝트 예상 종료일 및 지연일 계산.
         */
        LocalDate expectedEnd =
                Collections.max(
                        finish.values());

        int projectDelay =
                expectedEnd.isAfter(
                        input.projectPlannedEnd())

                        ? WorkdayCalendar.countWorkdays(
                                input.projectPlannedEnd()
                                        .plusDays(1),
                                expectedEnd)

                        : 0;

        /*
         * 선행 업무로부터 유입된 지연 계산.
         */
        Map<Long, Integer> inboundI05 =
                new HashMap<>();

        for (DependencyInput dep : relations) {

            TaskInput pred =
                    tasks.get(dep.predecessorId());

            TaskInput succ =
                    tasks.get(dep.successorId());

            int i04 =
                    WorkdayCalendar.countWorkdays(
                            pred.endDate().plusDays(1),
                            succ.startDate().minusDays(1));

            int i05 =
                    Math.max(
                            0,
                            i03Map.get(pred.id()) - i04);

            inboundI05.merge(
                    succ.id(),
                    i05,
                    Math::max);
        }

        List<MilestoneInput> milestones =
                input.milestones();

        Map<Long, ImpactValues> result =
                new LinkedHashMap<>();

        Set<Long> affectedSuccessors =
                new HashSet<>();

        Set<Long> lateMilestones =
                new HashSet<>();

        /*
         * 업무별 영향 범위 계산.
         */
        for (Long id : tasks.keySet()) {

            Set<Long> reach =
                    reachable(id, depSucc);

            int i06 = 0;

            LocalDate pathFinish =
                    finish.get(id);

            for (Long successorId : reach) {

                TaskInput successor =
                        tasks.get(successorId);

                if (finish.get(successorId)
                        .isAfter(successor.endDate())

                        || startDates.get(successorId)
                        .isAfter(successor.startDate())) {

                    i06++;

                    affectedSuccessors.add(
                            successorId);
                }

                if (finish.get(successorId)
                        .isAfter(pathFinish)) {

                    pathFinish =
                            finish.get(successorId);
                }
            }

            int i12 =
                    WorkdayCalendar.countWorkdays(
                            input.projectPlannedEnd()
                                    .plusDays(1),
                            pathFinish);

            int i05Inbound =
                    inboundI05.getOrDefault(id, 0);

            int i14 =
                    Math.max(
                            0,
                            i03Map.get(id) - i05Inbound);

            int i07 =
                    countAffectedMilestones(
                            id,
                            reach,
                            milestones,
                            finish,
                            lateMilestones);

            result.put(
                    id,
                    new ImpactValues(
                            i01Map.get(id),
                            finish.get(id),
                            i03Map.get(id),
                            i05Inbound,
                            i06,
                            i07,
                            i12,
                            i14));
        }

        return new Summary(
                result,
                expectedEnd,
                projectDelay,
                affectedSuccessors.size(),
                lateMilestones.size());
    }

    /**
     * 동일 프로젝트 내 예상 작업 일정과 지원 일정 충돌 검사.
     *
     * 지원자가 기존 담당 업무를 수행할 것으로
     * 예상되는 날짜에는 지원 공수를 배정하지 않는다.
     */
    private static void validateSupportSchedule(
            final RiskSupportPlan support,
            final Map<Long, TaskInput> tasks,
            final Map<Long, LocalDate> startDates,
            final Map<Long, LocalDate> primaryFinish) {

        for (var slot : support.slots()) {

            for (TaskInput task : tasks.values()) {

                if (task.id() == slot.taskId()
                        || task.completed()
                        || task.progressPercent() == 100
                        || !task.assigneeIds()
                                .contains(slot.personId())) {

                    continue;
                }

                final LocalDate start =
                        startDates.get(task.id());

                final LocalDate end =
                        primaryFinish.get(task.id());

                if (!slot.date().isBefore(start)
                        && !slot.date().isAfter(end)) {

                    throw new IllegalArgumentException(
                            "지원 담당자의 예상 업무 일정과 "
                            + "지원 일정이 충돌합니다. 날짜: "
                            + slot.date());
                }
            }
        }
    }

    private static int remainingDays(
            final DelayValues delay) {

        BigDecimal d07 =
                delay.d07();

        if (d07.signum() <= 0) {

            return 0;
        }

        return d07
                .setScale(
                        0,
                        RoundingMode.CEILING)
                .intValueExact();
    }

    private static Set<Long> reachable(
            final Long start,
            final Map<Long, List<Long>> succ) {

        Set<Long> seen =
                new HashSet<>();

        List<Long> stack =
                new ArrayList<>(succ.get(start));

        while (!stack.isEmpty()) {

            Long current =
                    stack.remove(stack.size() - 1);

            if (seen.add(current)) {

                stack.addAll(
                        succ.get(current));
            }
        }

        return seen;
    }

    private static int countAffectedMilestones(
            final Long id,
            final Set<Long> reach,
            final List<MilestoneInput> milestones,
            final Map<Long, LocalDate> finish,
            final Set<Long> lateMilestones) {

        int count = 0;

        for (MilestoneInput milestone : milestones) {

            Set<Long> members =
                    milestone.taskIds();

            LocalDate expected = null;

            for (Long member : members) {

                LocalDate date =
                        finish.get(member);

                if (date != null
                        && (expected == null
                        || date.isAfter(expected))) {

                    expected = date;
                }
            }

            if (expected == null
                    || !expected.isAfter(
                            milestone.targetDate())) {

                continue;
            }

            boolean linked =
                    members.contains(id)
                            || members.stream()
                                    .anyMatch(reach::contains);

            if (linked) {

                count++;

                lateMilestones.add(
                        milestone.id());
            }
        }

        return count;
    }

    private static LocalDate maxDate(
            final LocalDate a,
            final LocalDate b) {

        return a.isAfter(b) ? a : b;
    }
}