package org.wonik.coreviaai_be.domain.risk.engine.calc;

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
import org.wonik.coreviaai_be.domain.risk.engine.graph.TopologicalSorter;
import org.wonik.coreviaai_be.domain.risk.engine.graph.TopologicalSorter.Edge;
import org.wonik.coreviaai_be.domain.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.risk.engine.input.TaskInput;

/**
 * 영향 지표 I01~I13 (PDF 01, 파급효과). 프로젝트 안에서 계산한다.
 * 배정 가능 공수는 하루 1MD로 두고, 같은 담당자의 먼저 맡은 업무가 끝나야 다음 업무를 시작한다.
 */
public final class ImpactIndicators {

    private ImpactIndicators() {
    }

    /** 업무 단위 영향 값. */
    public record ImpactValues(
            int i01,
            LocalDate i02,
            int i03,
            int i06,
            int i07,
            boolean reachesProjectEnd) {
    }

    /** 프로젝트 전체 영향 요약. */
    public record Summary(
            Map<Long, ImpactValues> byTask,
            LocalDate projectExpectedEnd,
            int projectDelayDays) {
    }

    public static Summary compute(final RiskInput input, final Map<Long, DelayValues> delays) {
        Map<Long, TaskInput> tasks = new LinkedHashMap<>();
        for (TaskInput task : input.projectTasks()) {
            tasks.put(task.id(), task);
        }
        if (tasks.isEmpty()) {
            return new Summary(Map.of(), input.projectPlannedEnd(), 0);
        }

        Map<Long, List<Long>> depSucc = new HashMap<>();
        Map<Long, List<Long>> depPred = new HashMap<>();
        for (Long id : tasks.keySet()) {
            depSucc.put(id, new ArrayList<>());
            depPred.put(id, new ArrayList<>());
        }
        List<Edge> edges = new ArrayList<>();
        for (DependencyInput dep : input.dependencies()) {
            if (!tasks.containsKey(dep.predecessorId()) || !tasks.containsKey(dep.successorId())) {
                continue;
            }
            depSucc.get(dep.predecessorId()).add(dep.successorId());
            depPred.get(dep.successorId()).add(dep.predecessorId());
            edges.add(new Edge(dep.predecessorId(), dep.successorId()));
        }

        // 같은 담당자의 업무는 시작일(같으면 ID) 순서로 이어진다
        Map<Long, List<TaskInput>> byAssignee = new HashMap<>();
        for (TaskInput task : tasks.values()) {
            if (task.assigneeId() != null) {
                byAssignee.computeIfAbsent(task.assigneeId(), k -> new ArrayList<>()).add(task);
            }
        }
        Map<Long, Long> personPrev = new HashMap<>();
        for (List<TaskInput> list : byAssignee.values()) {
            list.sort((a, b) -> a.startDate().equals(b.startDate())
                    ? Long.compare(a.id(), b.id()) : a.startDate().compareTo(b.startDate()));
            for (int i = 1; i < list.size(); i++) {
                personPrev.put(list.get(i).id(), list.get(i - 1).id());
                edges.add(new Edge(list.get(i - 1).id(), list.get(i).id()));
            }
        }

        List<Long> order = TopologicalSorter.sort(tasks.keySet(), edges);

        Map<Long, LocalDate> finish = new HashMap<>();
        Map<Long, Integer> i01Map = new HashMap<>();
        Map<Long, Integer> i03Map = new HashMap<>();
        LocalDate base = input.baseDate();
        for (Long id : order) {
            TaskInput task = tasks.get(id);
            int i01 = remainingDays(delays.get(id));
            i01Map.put(id, i01);

            LocalDate candidate = maxDate(base.plusDays(1), task.startDate());
            for (Long pred : depPred.get(id)) {
                candidate = maxDate(candidate, finish.get(pred).plusDays(1));
            }
            Long prev = personPrev.get(id);
            if (prev != null) {
                candidate = maxDate(candidate, finish.get(prev).plusDays(1));
            }
            LocalDate start = WorkdayCalendar.nextWorkdayOnOrAfter(candidate);

            LocalDate expectedFinish = i01 == 0 ? base : WorkdayCalendar.nthWorkdayFrom(start, i01);
            finish.put(id, expectedFinish);

            int i03 = expectedFinish.isAfter(task.endDate())
                    ? WorkdayCalendar.countWorkdays(task.endDate().plusDays(1), expectedFinish) : 0;
            i03Map.put(id, i03);
        }

        LocalDate expectedEnd = Collections.max(finish.values());
        int projectDelay = expectedEnd.isAfter(input.projectPlannedEnd())
                ? WorkdayCalendar.countWorkdays(input.projectPlannedEnd().plusDays(1), expectedEnd) : 0;

        List<MilestoneInput> milestones = input.milestones();
        Map<Long, ImpactValues> result = new LinkedHashMap<>();
        for (Long id : tasks.keySet()) {
            Set<Long> reach = reachable(id, depSucc);
            int i06 = 0;
            for (Long s : reach) {
                if (finish.get(s).isAfter(tasks.get(s).endDate())) {
                    i06++;
                }
            }
            boolean reachesEnd = finish.get(id).equals(expectedEnd)
                    || reach.stream().anyMatch(s -> finish.get(s).equals(expectedEnd));
            int i07 = countAffectedMilestones(id, reach, milestones, finish);
            result.put(id, new ImpactValues(i01Map.get(id), finish.get(id), i03Map.get(id), i06, i07, reachesEnd));
        }
        return new Summary(result, expectedEnd, projectDelay);
    }

    /** I01: 남은 공수를 하루 1MD로 나눈 올림값. 남은 공수가 없으면 0. */
    private static int remainingDays(final DelayValues delay) {
        BigDecimal d07 = delay.d07();
        if (d07.signum() <= 0) {
            return 0;
        }
        return d07.setScale(0, RoundingMode.CEILING).intValueExact();
    }

    private static Set<Long> reachable(final Long start, final Map<Long, List<Long>> succ) {
        Set<Long> seen = new HashSet<>();
        List<Long> stack = new ArrayList<>(succ.get(start));
        while (!stack.isEmpty()) {
            Long cur = stack.remove(stack.size() - 1);
            if (seen.add(cur)) {
                stack.addAll(succ.get(cur));
            }
        }
        return seen;
    }

    /** I07: 해당 업무 또는 후행 업무가 연결된 마일스톤 중, 예상일이 목표일을 넘는 마일스톤 수. */
    private static int countAffectedMilestones(final Long id, final Set<Long> reach,
                                               final List<MilestoneInput> milestones,
                                               final Map<Long, LocalDate> finish) {
        int count = 0;
        for (MilestoneInput milestone : milestones) {
            Set<Long> members = milestone.taskIds();
            LocalDate expected = null;
            for (Long member : members) {
                LocalDate f = finish.get(member);
                if (f != null && (expected == null || f.isAfter(expected))) {
                    expected = f;
                }
            }
            if (expected == null || !expected.isAfter(milestone.targetDate())) {
                continue;
            }
            boolean linked = members.contains(id) || members.stream().anyMatch(reach::contains);
            if (linked) {
                count++;
            }
        }
        return count;
    }

    private static LocalDate maxDate(final LocalDate a, final LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
