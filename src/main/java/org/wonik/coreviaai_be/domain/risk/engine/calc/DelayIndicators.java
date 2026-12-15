package org.wonik.coreviaai_be.domain.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.wonik.coreviaai_be.domain.risk.engine.input.TaskInput;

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

        int d01 = WorkdayCalendar.countWorkdays(start, end);
        int d02 = baseDate.isBefore(start) ? 0
                : WorkdayCalendar.countWorkdays(start, minDate(baseDate, end));
        LocalDate remainStart = maxDate(baseDate.plusDays(1), start);
        int d03 = WorkdayCalendar.countWorkdays(remainStart, end);

        BigDecimal d04 = d01 == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(d02).multiply(HUNDRED)
                        .divide(BigDecimal.valueOf(d01), SCALE, RoundingMode.HALF_UP);
        BigDecimal progress = BigDecimal.valueOf(task.progressPercent());
        BigDecimal d05 = progress.subtract(d04);

        BigDecimal md = task.estimatedMd();
        BigDecimal d06 = md.multiply(progress).divide(HUNDRED, SCALE, RoundingMode.HALF_UP);
        BigDecimal d07 = md.multiply(HUNDRED.subtract(progress)).divide(HUNDRED, SCALE, RoundingMode.HALF_UP);

        BigDecimal d08 = BigDecimal.valueOf(availableDays(task, baseDate, projectTasks));
        BigDecimal d09 = d07.subtract(d08);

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

        int d11 = baseDate.isAfter(end) ? (int) ChronoUnit.DAYS.between(end, baseDate) : 0;

        return new DelayValues(d01, d02, d03, d04, d05, d06, d07, d08, d09, d10, zeroCapacity, d11);
    }

    /**
     * D08: 남은 계획 기간 중 담당자가 같은 프로젝트에서 먼저 맡은 업무에 쓰이지 않는 영업일 수.
     * 먼저 맡은 업무는 시작일이 빠르거나, 시작일이 같으면 ID가 작은 업무다.
     */
    private static int availableDays(final TaskInput task, final LocalDate baseDate,
                                     final List<TaskInput> projectTasks) {
		if (task.assigneeIds().isEmpty()) {
            return 0;
        }
        LocalDate windowStart = maxDate(baseDate.plusDays(1), task.startDate());
        List<LocalDate> window = workdaysBetween(windowStart, task.endDate());
        Set<LocalDate> occupied = new HashSet<>();
        for (TaskInput other : projectTasks) {
            if (other.id() == task.id() || other.completed()
					|| java.util.Collections.disjoint(task.assigneeIds(), other.assigneeIds())
                    || !isEarlier(other, task)) {
                continue;
            }
            occupied.addAll(workdaysBetween(maxDate(windowStart, other.startDate()), other.endDate()));
        }
        int free = 0;
        for (LocalDate day : window) {
            if (!occupied.contains(day)) {
                free++;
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
