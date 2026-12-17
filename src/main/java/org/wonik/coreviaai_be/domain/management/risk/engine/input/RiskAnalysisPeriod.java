package org.wonik.coreviaai_be.domain.management.risk.engine.input;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;

/**
 * 리스크 분석 대상 기간.
 *
 * 분석 기준일과 분석 대상 기간은 별도로 관리한다.
 * 기본 분석 기간은 기준일 다음 첫 영업일부터 5영업일이다.
 */
public record RiskAnalysisPeriod(
        LocalDate startDate,
        LocalDate endDate) {

    private static final int DEFAULT_WORKDAYS = 5;
    private static final int MAX_CALENDAR_DAYS = 90;

    public RiskAnalysisPeriod {

        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException(
                    "분석 시작일과 종료일은 필수입니다.");
        }

        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "분석 시작일은 종료일보다 늦을 수 없습니다.");
        }

        long calendarDays =
                ChronoUnit.DAYS.between(startDate, endDate) + 1;

        if (calendarDays > MAX_CALENDAR_DAYS) {
            throw new IllegalArgumentException(
                    "분석 기간은 최대 90일까지 설정할 수 있습니다.");
        }
    }

    /**
     * 기본 분석 기간: 기준일 다음 첫 영업일부터 5영업일.
     */
    public static RiskAnalysisPeriod defaultFor(
            final LocalDate baseDate) {

        if (baseDate == null) {
            throw new IllegalArgumentException(
                    "분석 기준일은 필수입니다.");
        }

        List<LocalDate> days =
                OverloadIndicators.analysisDays(
                        baseDate,
                        baseDate.plusDays(1),
                        baseDate.plusDays(14))
                        .stream()
                        .limit(DEFAULT_WORKDAYS)
                        .toList();

        return new RiskAnalysisPeriod(
                days.get(0),
                days.get(days.size() - 1));
    }

    /**
     * 기준일 이후 실제 분석에 포함되는 영업일.
     * 과거 업무 실적을 현재 데이터로 복원하지 않는다.
     */
    public List<LocalDate> workdays(
            final LocalDate baseDate) {

        if (baseDate == null) {
            throw new IllegalArgumentException(
                    "분석 기준일은 필수입니다.");
        }

        return OverloadIndicators.analysisDays(
                baseDate,
                startDate,
                endDate);
    }

    /**
     * 분석 대상 영업일 수.
     */
    public int workdayCount(
            final LocalDate baseDate) {

        return workdays(baseDate).size();
    }

    /**
     * 종합 리스크 분석에 사용할 수 있는 기간인지 확인한다.
     */
    public void validateFor(
            final LocalDate baseDate) {

        if (workdays(baseDate).isEmpty()) {
            throw new IllegalArgumentException(
                    "분석 기간에 기준일 이후 영업일이 포함되어야 합니다.");
        }
    }
}