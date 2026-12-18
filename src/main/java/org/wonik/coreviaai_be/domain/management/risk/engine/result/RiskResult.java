package org.wonik.coreviaai_be.domain.management.risk.engine.result;

import java.time.LocalDate;
import java.util.List;

/**
 * 엔진 계산 결과 한 벌. 저장과 표시는 호출하는 쪽 책임이다.
 *
 * @param tasks 업무별 결과 (정렬하지 않는다. 정렬은 표시 계층에서 한다)
 * @param persons 담당자별 과부하 결과
 */
public record RiskResult(
        long projectId,
        LocalDate baseDate,
        LocalDate projectPlannedEnd,
        LocalDate projectExpectedEnd,
        int projectDelayDays,
        List<TaskRiskResult> tasks,
        List<PersonLoadResult> persons,
        RiskScoreBasis scoreBasis) {

    public RiskResult(long projectId, LocalDate baseDate, LocalDate projectPlannedEnd,
            LocalDate projectExpectedEnd, int projectDelayDays, List<TaskRiskResult> tasks,
            List<PersonLoadResult> persons) {
        this(projectId, baseDate, projectPlannedEnd, projectExpectedEnd, projectDelayDays, tasks, persons, null);
    }

    public RiskResult {
        tasks = List.copyOf(tasks);
        persons = List.copyOf(persons);
    }
}
