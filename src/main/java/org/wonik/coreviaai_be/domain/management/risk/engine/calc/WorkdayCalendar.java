package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;

/** 영업일 계산. 월~금 기준이며 공휴일은 고려하지 않는다 (PDF 가정). */
public final class WorkdayCalendar {

    private WorkdayCalendar() {
    }

    public static boolean isWorkday(final LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY;
    }

    /** from~to(양끝 포함)의 영업일 수. from이 to보다 늦으면 0. */
    public static int countWorkdays(final LocalDate from, final LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            return 0;
        }
        int count = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (isWorkday(d)) {
                count++;
            }
        }
        return count;
    }

    /** date 이상에서 처음 나오는 영업일. */
    public static LocalDate nextWorkdayOnOrAfter(final LocalDate date) {
        LocalDate d = date;
        while (!isWorkday(d)) {
            d = d.plusDays(1);
        }
        return d;
    }

    /**
     * 균등 분담 기준 예상 작업일. 담당자별 하루 1MD, 양수 공수는 영업일 단위로 올림한다.
     * 미배정 업무는 기존 예상 일정의 1인 환산값을 유지한다(실제 가용 공수는 0).
     */
    public static int requiredWorkdays(final BigDecimal remainingMd, final int assigneeCount) {
        if (remainingMd.signum() <= 0) {
            return 0;
        }
        return remainingMd.divide(BigDecimal.valueOf(Math.max(1, assigneeCount)), 0, RoundingMode.CEILING)
                .intValueExact();
    }

    /** start를 1번째 영업일로 보고 n번째 영업일. n은 1 이상이어야 한다. */
    public static LocalDate nthWorkdayFrom(final LocalDate start, final int n) {
        if (n < 1) {
            throw new IllegalArgumentException("n은 1 이상이어야 합니다: " + n);
        }
        LocalDate d = nextWorkdayOnOrAfter(start);
        for (int i = 1; i < n; i++) {
            d = nextWorkdayOnOrAfter(d.plusDays(1));
        }
        return d;
    }
}
