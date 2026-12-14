package org.wonik.coreviaai_be.domain.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.wonik.coreviaai_be.domain.risk.engine.input.TaskInput;

/**
 * 과부하 지표 W01~W07 (PDF 01, 업무 과부하). 담당자 단위이며 모든 프로젝트의 업무를 합산한다.
 * 분석 기간은 기준일 다음 영업일부터 5영업일, 담당자 가용량은 하루 1MD.
 */
public final class OverloadIndicators {

    static final int ANALYSIS_WORKDAYS = 5;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 2;

    private OverloadIndicators() {
    }

    /** 담당자 한 명의 과부하 결과. */
    public record PersonLoad(
            BigDecimal w01,
            BigDecimal w02,
            BigDecimal w03,
            BigDecimal w04) {
    }

    /**
     * @param personId 담당자 ID
     * @param personTasks 담당자가 맡은 모든 프로젝트의 업무
     */
    public static PersonLoad compute(final long personId, final LocalDate baseDate,
                                     final List<TaskInput> personTasks) {
        List<LocalDate> analysis = analysisDays(baseDate);
        Set<LocalDate> analysisSet = Set.copyOf(analysis);

        BigDecimal w01 = BigDecimal.ZERO;
        for (TaskInput task : personTasks) {
			if (task.completed() || !task.assigneeIds().contains(personId)) {
                continue;
            }
            w01 = w01.add(w07(task, baseDate, analysisSet));
        }
        BigDecimal w02 = BigDecimal.valueOf(analysis.size());
        BigDecimal w03 = w01.subtract(w02);
        BigDecimal w04 = w02.signum() == 0 ? null
                : w01.multiply(HUNDRED).divide(w02, SCALE, RoundingMode.HALF_UP);
        return new PersonLoad(w01.setScale(SCALE, RoundingMode.HALF_UP), w02, w03.setScale(SCALE, RoundingMode.HALF_UP), w04);
    }

    /**
     * W07: 업무의 남은 공수(D07)를 남은 영업일(D03) 기준으로 나눈 뒤, 분석 기간과 겹치는 날 수만큼 곱한다.
     * 마감이 지나 남은 영업일이 0이면 남은 공수 전부를 분석 기간에 둔다.
     */
    static BigDecimal w07(final TaskInput task, final LocalDate baseDate, final Set<LocalDate> analysisSet) {
		BigDecimal perAssigneeEffort = task.assigneeIds().isEmpty() ? BigDecimal.ZERO
			: task.estimatedMd().divide(BigDecimal.valueOf(task.assigneeIds().size()), 6, RoundingMode.HALF_UP);
		BigDecimal remaining = perAssigneeEffort
                .multiply(HUNDRED.subtract(BigDecimal.valueOf(task.progressPercent())))
                .divide(HUNDRED, 4, RoundingMode.HALF_UP);
        if (remaining.signum() == 0) {
            return BigDecimal.ZERO;
        }
        LocalDate windowStart = maxDate(baseDate.plusDays(1), task.startDate());
        List<LocalDate> window = DelayIndicators.workdaysBetween(windowStart, task.endDate());
        if (window.isEmpty()) {
            // 마감 경과: 남은 공수 전부를 분석 기간 첫 영업일에 둔다
            return remaining;
        }
        long overlap = window.stream().filter(analysisSet::contains).count();
        return remaining.multiply(BigDecimal.valueOf(overlap))
                .divide(BigDecimal.valueOf(window.size()), 4, RoundingMode.HALF_UP);
    }

    /** 기준일 다음 영업일부터 5영업일. */
    static List<LocalDate> analysisDays(final LocalDate baseDate) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = baseDate.plusDays(1); days.size() < ANALYSIS_WORKDAYS; d = d.plusDays(1)) {
            if (WorkdayCalendar.isWorkday(d)) {
                days.add(d);
            }
        }
        return days;
    }

    private static LocalDate maxDate(final LocalDate a, final LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
