package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

/**
 * 과부하 지표 W01~W07 (PDF 01, 업무 과부하). 담당자 단위이며 모든 프로젝트의 업무를 합산한다.
 * 공식 분석 기간은 기준일 다음 영업일부터 5영업일, 담당자 가용량은 하루 1MD.
 */
public final class OverloadIndicators {

    static final int ANALYSIS_WORKDAYS = 5;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 2;

    private OverloadIndicators() {
    }

    /**
     * 담당자 한 명의 과부하 결과 (명세 "업무 과부하 감지").
     *
     * @param w01 기간 내 잔여 예상 공수(MD). 담당자가 맡은 미완료 업무의 W07 합계.
     * @param w02 기간 내 잔여 가용 공수(MD). 분석 기간의 영업일 수 × 하루 1MD. 공식 계산은 5.
     * @param w03 공수 초과량(MD). w01 − w02. 양수이면 과부하 위험, 0 이하이면 정상이다.
     * @param w04 업무 부하율(%). w01 ÷ w02 × 100. w02가 0이면 null.
     */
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
        return computeInDays(personId, baseDate, personTasks, analysisDays(baseDate));
    }

    /** 기간 조회용. 공식 계산의 기본 5영업일과 같은 W 지표 계산식을 사용한다. */
    public static PersonLoad computeForPeriod(final long personId, final LocalDate baseDate,
                                             final List<TaskInput> personTasks,
                                             final LocalDate startDate, final LocalDate endDate) {
        return computeInDays(personId, baseDate, personTasks, analysisDays(baseDate, startDate, endDate));
    }

    private static PersonLoad computeInDays(final long personId, final LocalDate baseDate,
                                            final List<TaskInput> personTasks, final List<LocalDate> analysis) {
        Set<LocalDate> analysisSet = Set.copyOf(analysis);

        // W01: 담당자가 맡은 미완료 업무의 W07을 모두 더한다. 여러 프로젝트의 업무를 합산한다.
        BigDecimal w01 = BigDecimal.ZERO;
        for (TaskInput task : personTasks) {
            w01 = w01.add(taskDemandInPeriod(personId, task, baseDate, analysisSet));
        }
        // W02: 기간 내 가용 공수(MD) = 분석 기간 영업일 수 × 1MD (현재 5)
        // W03: 공수 초과량(MD) = W01 − W02. 양수이면 과부하 위험이다.
        BigDecimal w02 = BigDecimal.valueOf(analysis.size());
        BigDecimal w03 = w01.subtract(w02);
        // W04: 업무 부하율(%) = W01 ÷ W02 × 100. W02가 0이면 계산하지 않는다.
        BigDecimal w04 = w02.signum() == 0 ? null
                : w01.multiply(HUNDRED).divide(w02, SCALE, RoundingMode.HALF_UP);
        return new PersonLoad(w01.setScale(SCALE, RoundingMode.HALF_UP), w02, w03.setScale(SCALE, RoundingMode.HALF_UP), w04);
    }

    /** 개인 공수 내역용 기간 기여량. 합계 계산과 동일한 W07을 사용한다(반올림 전 4자리). */
    public static BigDecimal taskDemandInPeriod(final long personId, final TaskInput task,
                                                final LocalDate baseDate, final Set<LocalDate> days) {
        return task.completed() || !task.assigneeIds().contains(personId)
                ? BigDecimal.ZERO : w07(task, baseDate, days);
    }

    /**
     * W07: 기간 내 업무별 예상 공수(MD) = D07 × W06 ÷ W05.
     * <ul>
     *   <li>D07: 잔여 예상 공수. 예상 공수 × (100 − 진척률) ÷ 100 (DelayIndicators의 D07과 같은 식이다).</li>
     *   <li>W05: 잔여 영업일. 기준일 다음 날(시작 전이면 시작일)부터 종료일까지의 영업일 수 (= D03).</li>
     *   <li>W06: 기간 내 잔여 영업일. W05 중 분석 기간에 든 날의 수.</li>
     * </ul>
     * W05가 0이면 기존 정책대로 기준일 다음 첫 영업일에 잔여량을 반영한다.
     * 선택한 기간에 그 날이 없으면 해당 업무의 W07은 0이다. 공식 5영업일 계산은 변하지 않는다.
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
            // 기준일 다음 첫 영업일이 선택 기간에 있을 때만 잔여 공수를 반영한다.
            return analysisSet.contains(WorkdayCalendar.nextWorkdayOnOrAfter(baseDate.plusDays(1)))
                    ? remaining : BigDecimal.ZERO;
        }
        long overlap = window.stream().filter(analysisSet::contains).count();
        return remaining.multiply(BigDecimal.valueOf(overlap))
                .divide(BigDecimal.valueOf(window.size()), 4, RoundingMode.HALF_UP);
    }

    /** 분석 기간: 기준일 다음 날부터 영업일 5개를 고른다. 주말은 건너뛴다. */
    static List<LocalDate> analysisDays(final LocalDate baseDate) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = baseDate.plusDays(1); days.size() < ANALYSIS_WORKDAYS; d = d.plusDays(1)) {
            if (WorkdayCalendar.isWorkday(d)) {
                days.add(d);
            }
        }
        return days;
    }

    /** 지정 기간 중 기준일 이후인 영업일만 사용한다. 과거 실적을 재구성하지 않는다. */
    public static List<LocalDate> analysisDays(final LocalDate baseDate, final LocalDate startDate,
                                               final LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("startDate must not be after endDate");
        }
        final LocalDate start = maxDate(baseDate.plusDays(1), startDate);
        if (start.isAfter(endDate)) {
            return List.of();
        }
        return start.datesUntil(endDate.plusDays(1)).filter(WorkdayCalendar::isWorkday).toList();
    }

    private static LocalDate maxDate(final LocalDate a, final LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
