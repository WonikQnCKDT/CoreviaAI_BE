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
 * 영향 지표 I01~I14 (PDF 01 "지연은 어디까지 이어질까?", 명세 "일정 영향도 분석"). 프로젝트 안에서 계산한다.
 * 배정 가능 공수는 하루 1MD로 두고, 같은 담당자의 먼저 맡은 업무가 끝나야 다음 업무를 시작한다.
 * 모든 업무는 필수 업무로 본다(PDF 01 예시 8쪽).
 */
public final class ImpactIndicators {

    private ImpactIndicators() {
    }

    /**
     * 업무 단위 영향 값.
     *
     * @param i01 잔여 예상 소요 영업일. 남은 공수(D07)를 하루 1MD로 나눈 올림값. 남은 공수가 없으면 0.
     * @param i02 예상 완료일. 예상 시작일(I10)부터 i01번째 영업일. i01이 0이면 기준일이다.
     * @param i03 업무 예상 지연일(영업일). 계획 종료일 다음 날부터 예상 완료일까지. 늦지 않으면 0.
     * @param i05Inbound 유입 지연(영업일). 선행 업무에서 들어온 I05 중 최댓값. 선행 업무가 없으면 0.
     * @param i06 영향 후행 업무 수. 직·간접 후행 업무 중 시작 또는 완료가 계획보다 밀린 업무 수. 중복은 제외한다.
     * @param i07 영향 마일스톤 수. 이 업무 또는 후행 업무가 연결된 마일스톤 중 예상일이 목표일을 넘는 수.
     * @param i12 업무 경로 마감 초과일(영업일). 이 업무와 후행 업무 중 가장 늦은 예상 완료일이 계획 종료일을 넘긴 영업일 수.
     * @param i14 자체 추가 지연일(영업일). max(0, I03 − 유입 지연). 선행 업무가 없으면 I03과 같다.
     */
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

    /**
     * 프로젝트 전체 영향 요약.
     *
     * @param byTask 업무 ID별 영향 값
     * @param projectExpectedEnd 프로젝트 예상 종료일(I13). 모든 업무의 예상 완료일 중 가장 늦은 날.
     * @param projectDelayDays 프로젝트 예상 지연일(I08, 영업일). 계획 종료일 다음 날부터 I13까지. 늦지 않으면 0.
     */
    public record Summary(
            Map<Long, ImpactValues> byTask,
            LocalDate projectExpectedEnd,
            int projectDelayDays,
            int affectedSuccessors,
            int lateMilestones) {

        public Summary(Map<Long, ImpactValues> byTask, LocalDate projectExpectedEnd, int projectDelayDays) {
            this(byTask, projectExpectedEnd, projectDelayDays, 0, 0);
        }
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
        // 명세의 선후행 관계 = 입력된 의존 관계. I04·I05·I14는 이 관계만으로 계산한다.
        List<DependencyInput> relations = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        for (DependencyInput dep : input.dependencies()) {
            if (!tasks.containsKey(dep.predecessorId()) || !tasks.containsKey(dep.successorId())) {
                continue;
            }
            relations.add(dep);
            depSucc.get(dep.predecessorId()).add(dep.successorId());
            depPred.get(dep.successorId()).add(dep.predecessorId());
            edges.add(new Edge(dep.predecessorId(), dep.successorId()));
        }

        // 같은 담당자의 업무는 시작일(같으면 ID) 순서로 이어진다. 계산 순서에만 쓰며 선후행 관계로 보지 않는다.
        Map<Long, List<TaskInput>> byAssignee = new HashMap<>();
		for (TaskInput task : tasks.values()) {
			for (Long assigneeId : task.assigneeIds()) {
				byAssignee.computeIfAbsent(assigneeId, k -> new ArrayList<>()).add(task);
			}
        }
		Map<Long, Set<Long>> personPrevs = new HashMap<>();
        for (List<TaskInput> list : byAssignee.values()) {
            list.sort((a, b) -> a.startDate().equals(b.startDate())
                    ? Long.compare(a.id(), b.id()) : a.startDate().compareTo(b.startDate()));
            for (int i = 1; i < list.size(); i++) {
				personPrevs.computeIfAbsent(list.get(i).id(), key -> new HashSet<>()).add(list.get(i - 1).id());
                edges.add(new Edge(list.get(i - 1).id(), list.get(i).id()));
            }
        }

        List<Long> order = TopologicalSorter.sort(tasks.keySet(), edges);

        Map<Long, LocalDate> finish = new HashMap<>();
        Map<Long, LocalDate> startDates = new HashMap<>();
        Map<Long, Integer> i01Map = new HashMap<>();
        Map<Long, Integer> i03Map = new HashMap<>();
        LocalDate base = input.baseDate();
        for (Long id : order) {
            TaskInput task = tasks.get(id);
            int i01 = remainingDays(delays.get(id));
            i01Map.put(id, i01);

            // I10 후보: 기준일 다음 날, 계획 시작일, 선행 업무 예상 완료 다음 날, 같은 담당자의 직전 업무 예상 완료 다음 날 중 가장 늦은 날.
            LocalDate candidate = maxDate(base.plusDays(1), task.startDate());
            for (Long pred : depPred.get(id)) {
                candidate = maxDate(candidate, finish.get(pred).plusDays(1));
            }
			for (Long prev : personPrevs.getOrDefault(id, Set.of())) {
				candidate = maxDate(candidate, finish.get(prev).plusDays(1));
            }
            LocalDate start = WorkdayCalendar.nextWorkdayOnOrAfter(candidate);
            startDates.put(id, start);

            // I02: 예상 완료일 = 예상 시작일부터 i01번째 영업일. 남은 공수가 없으면 기준일이다.
            LocalDate expectedFinish = i01 == 0 ? base : WorkdayCalendar.nthWorkdayFrom(start, i01);
            finish.put(id, expectedFinish);

            // I03: 업무 예상 지연일 = 계획 종료일 다음 날부터 예상 완료일까지의 영업일 수. 늦지 않으면 0.
            int i03 = expectedFinish.isAfter(task.endDate())
                    ? WorkdayCalendar.countWorkdays(task.endDate().plusDays(1), expectedFinish) : 0;
            i03Map.put(id, i03);
        }

        // I13: 프로젝트 예상 종료일 = 모든 업무 예상 완료일 중 가장 늦은 날
        LocalDate expectedEnd = Collections.max(finish.values());
        // I08: 프로젝트 예상 지연일 = 계획 종료일 다음 날부터 I13까지 영업일 수. 늦지 않으면 0.
        int projectDelay = expectedEnd.isAfter(input.projectPlannedEnd())
                ? WorkdayCalendar.countWorkdays(input.projectPlannedEnd().plusDays(1), expectedEnd) : 0;

        // I04·I05: 선후행 관계마다 계획상 여유(I04)와 전달되는 지연(I05)을 구하고, 후행 업무별로 최댓값을 남긴다.
        Map<Long, Integer> inboundI05 = new HashMap<>();
        for (DependencyInput dep : relations) {
            TaskInput pred = tasks.get(dep.predecessorId());
            TaskInput succ = tasks.get(dep.successorId());
            // I04: 계획상 여유 영업일. 선행 계획 종료일과 후행 계획 시작일 사이(양 끝 제외). 겹치거나 붙어 있으면 0.
            int i04 = WorkdayCalendar.countWorkdays(pred.endDate().plusDays(1), succ.startDate().minusDays(1));
            // I05: 후행 업무에 전달되는 지연 = max(0, 선행 I03 − I04)
            int i05 = Math.max(0, i03Map.get(pred.id()) - i04);
            inboundI05.merge(succ.id(), i05, Math::max);
        }

        List<MilestoneInput> milestones = input.milestones();
        Map<Long, ImpactValues> result = new LinkedHashMap<>();
        Set<Long> affectedSuccessors = new HashSet<>();
        Set<Long> lateMilestones = new HashSet<>();
        for (Long id : tasks.keySet()) {
            Set<Long> reach = reachable(id, depSucc);
            // I06: 직·간접 후행 업무 중 시작 또는 완료가 계획보다 밀린 업무 수
            int i06 = 0;
            // I12 계산용: 이 업무와 후행 업무 중 가장 늦은 예상 완료일
            LocalDate pathFinish = finish.get(id);
            for (Long s : reach) {
                TaskInput succ = tasks.get(s);
                if (finish.get(s).isAfter(succ.endDate()) || startDates.get(s).isAfter(succ.startDate())) {
                    i06++;
                    affectedSuccessors.add(s);
                }
                if (finish.get(s).isAfter(pathFinish)) {
                    pathFinish = finish.get(s);
                }
            }
            // I12: 업무 경로 마감 초과일 = 경로 최종 완료일이 계획 종료일 다음 날부터 몇 영업일 넘었는지. 넘지 않으면 0.
            int i12 = WorkdayCalendar.countWorkdays(input.projectPlannedEnd().plusDays(1), pathFinish);
            int i05Inbound = inboundI05.getOrDefault(id, 0);
            // I14: 자체 추가 지연 = max(0, I03 − 유입 지연). 선행 업무가 없으면 유입 지연은 0이다.
            int i14 = Math.max(0, i03Map.get(id) - i05Inbound);
            int i07 = countAffectedMilestones(id, reach, milestones, finish, lateMilestones);
            result.put(id, new ImpactValues(
                    i01Map.get(id), finish.get(id), i03Map.get(id), i05Inbound, i06, i07, i12, i14));
        }
        return new Summary(result, expectedEnd, projectDelay, affectedSuccessors.size(), lateMilestones.size());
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

    /**
     * I07: 영향 마일스톤 수. 마일스톤 예상일(I11) = 연결 업무 예상 완료일의 최댓값.
     * 예상일이 목표일을 넘고, 이 업무가 마일스톤에 연결되었거나 후행 업무가 연결된 마일스톤만 센다. 마일스톤마다 한 번만 센다.
     */
    private static int countAffectedMilestones(final Long id, final Set<Long> reach,
                                               final List<MilestoneInput> milestones,
                                               final Map<Long, LocalDate> finish, final Set<Long> lateMilestones) {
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
                lateMilestones.add(milestone.id());
            }
        }
        return count;
    }

    private static LocalDate maxDate(final LocalDate a, final LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
