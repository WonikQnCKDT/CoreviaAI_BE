package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

/**
 * 지연 지표 D01~D11 계산. 같은 프로젝트 안에서만 계산한다 (D08 포함).
 */
public final class DelayIndicators {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 2;

    private DelayIndicators() {
    }

    /**
     * @param task 계산할 업무
     * @param baseDate 기준일
     * @param projectTasks 같은 프로젝트의 모든 업무 (D08의 중복 배정 제외용)
     */
    public static DelayValues compute(final TaskInput task, final LocalDate baseDate,
                                      final List<TaskInput> projectTasks) {
        LocalDate start = task.startDate();
        LocalDate end = task.endDate();

        // D01: 계획 시작일~종료일의 영업일 수 (양끝 포함)
        int d01 = WorkdayCalendar.countWorkdays(start, end);
        // D02: 기준일까지 지난 영업일 수. 시작 전이면 0, 종료 후에는 기간 안으로 자른다.
        int d02 = baseDate.isBefore(start) ? 0
                : WorkdayCalendar.countWorkdays(start, minDate(baseDate, end));
        // D03: 기준일 다음 날(시작 전이면 시작일)부터 종료일까지의 영업일 수 (잔여 기간)
        LocalDate remainStart = maxDate(baseDate.plusDays(1), start);
        int d03 = WorkdayCalendar.countWorkdays(remainStart, end);

        // D04: 기간 경과율(%). 계획 기간 중 지난 영업일 비율이며, 계획상 진척률로 쓴다. D01이 0이면 0이다.
        BigDecimal d04 = d01 == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(d02).multiply(HUNDRED)
                        .divide(BigDecimal.valueOf(d01), SCALE, RoundingMode.HALF_UP);
        // D05: 진척률 차이(%p). 실제 진척률 − 계획 진척률(D04). 음수이면 계획보다 늦다.
        BigDecimal progress = BigDecimal.valueOf(task.progressPercent());
        BigDecimal d05 = progress.subtract(d04);

        // D06: 완료 환산 공수(MD) = 예상 공수 × 진척률 ÷ 100. 실제 투입 시간과 다를 수 있다.
        // D07: 잔여 예상 공수(MD) = 예상 공수 − D06
        BigDecimal md = task.estimatedMd();
        BigDecimal d06 = md.multiply(progress).divide(HUNDRED, SCALE, RoundingMode.HALF_UP);
        BigDecimal d07 = md.multiply(HUNDRED.subtract(progress)).divide(HUNDRED, SCALE, RoundingMode.HALF_UP);

        // D08: 잔여 가용 공수(MD). 아래 availableDays 참고.
        BigDecimal d08 = BigDecimal.valueOf(availablePersonDays(task, baseDate, projectTasks));
        // D09: 공수 부족량(MD) = D07 − D08. 양수이면 부족, 음수이면 여유.
        BigDecimal d09 = d07.subtract(d08);

        // D10: 잔여 공수 부하율(%) = D07 ÷ D08 × 100. D08이 0이면 계산하지 않고 zeroCapacity를 true로 둔다.
        boolean zeroCapacity = d08.signum() == 0;
        BigDecimal d10;
        if (zeroCapacity) {
            d10 = null;
        } else {
            d10 = d07.multiply(HUNDRED).divide(d08, SCALE, RoundingMode.HALF_UP);
        }
        // 가용 공수가 0인데 남은 작업이 없으면 부하율은 0으로 본다
        if (zeroCapacity && d07.signum() == 0) {
            d10 = BigDecimal.ZERO.setScale(SCALE);
            zeroCapacity = false;
        }

        // D11: 마감 경과일(영업일). 종료일 다음 날부터 기준일까지의 영업일 수. 마감 전과 당일은 0이다.
        int d11 = WorkdayCalendar.countWorkdays(end.plusDays(1), baseDate);

        return new DelayValues(d01, d02, d03, d04, d05, d06, d07, d08, d09, d10, zeroCapacity, d11);
    }

    /**
     * D08: 담당자별 잔여 가용 영업일 × 1MD의 합계.
     * 같은 프로젝트에서 먼저 맡은 미완료 업무와 겹치는 날은 해당 담당자에게만 제외한다.
     * 먼저 맡은 업무는 시작일이 빠르거나, 시작일이 같으면 ID가 작은 업무다.
     * 다른 프로젝트 부하는 W 지표에서 계산하며 미배정 업무의 가용 공수는 0이다.
     */
    private static int availablePersonDays(final TaskInput task, final LocalDate baseDate,
                                           final List<TaskInput> projectTasks) {
        if (task.assigneeIds().isEmpty()) {
            return 0;
        }
        LocalDate windowStart = maxDate(baseDate.plusDays(1), task.startDate());
        List<LocalDate> window = workdaysBetween(windowStart, task.endDate());
        Map<Long, Set<LocalDate>> occupied = new HashMap<>();
        for (TaskInput other : projectTasks) {
            if (other.id() == task.id() || other.completed()
                    || !isEarlier(other, task)) {
                continue;
            }
            for (Long assignee : other.assigneeIds()) {
                if (task.assigneeIds().contains(assignee)) {
                    occupied.computeIfAbsent(assignee, key -> new HashSet<>())
                            .addAll(workdaysBetween(maxDate(windowStart, other.startDate()),
                                    minDate(task.endDate(), other.endDate())));
                }
            }
        }
        int free = 0;
        for (Long assignee : task.assigneeIds()) {
            Set<LocalDate> busy = occupied.getOrDefault(assignee, Set.of());
            for (LocalDate day : window) {
                if (!busy.contains(day)) {
                    free++;
                }
            }
        }
        return free;
    }

    private static boolean isEarlier(final TaskInput other, final TaskInput task) {
        return other.startDate().isBefore(task.startDate())
                || (other.startDate().equals(task.startDate()) && other.id() < task.id());
    }

    /** from~to 사이의 영업일 목록. 범위가 비어 있으면 빈 목록. */
    static List<LocalDate> workdaysBetween(final LocalDate from, final LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (WorkdayCalendar.isWorkday(d)) {
                days.add(d);
            }
        }
        return days;
    }

    private static LocalDate minDate(final LocalDate a, final LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate maxDate(final LocalDate a, final LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
