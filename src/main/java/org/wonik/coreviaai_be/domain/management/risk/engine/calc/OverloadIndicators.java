package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

/**
 * 과부하 지표 W01~W07.
 *
 * 담당자 단위로 모든 프로젝트의 업무를 합산한다.
 * 공식 분석 기간은 기준일 다음 영업일부터 5영업일이며,
 * 담당자 가용 공수는 하루 1MD이다.
 *
 * 공식 분석, 기간별 분석 및 가상 지원 공수 분석에
 * 동일한 계산식을 사용한다.
 */
public final class OverloadIndicators {

    static final int ANALYSIS_WORKDAYS = 5;

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private static final int SCALE = 2;

    private OverloadIndicators() {
    }

    /**
     * 담당자 한 명의 업무 과부하 분석 결과.
     *
     * W01: 기간 내 잔여 예상 공수
     * W02: 기간 내 잔여 가용 공수
     * W03: 공수 초과량
     * W04: 업무 부하율
     */
    public record PersonLoad(
            BigDecimal w01,
            BigDecimal w02,
            BigDecimal w03,
            BigDecimal w04) {
    }

    /**
     * 기존 공식 5영업일 분석.
     */
    public static PersonLoad compute(
            final long personId,
            final LocalDate baseDate,
            final List<TaskInput> personTasks) {

        return computeInDays(
                personId,
                baseDate,
                personTasks,
                analysisDays(baseDate),
                BigDecimal.ZERO);
    }

    /**
     * 사용자 지정 분석 기간의 업무 과부하 계산.
     */
    public static PersonLoad computeForPeriod(
            final long personId,
            final LocalDate baseDate,
            final List<TaskInput> personTasks,
            final LocalDate startDate,
            final LocalDate endDate) {

        return computeForPeriod(
                personId,
                baseDate,
                personTasks,
                startDate,
                endDate,
                BigDecimal.ZERO);
    }

    /**
     * 가상 지원 공수를 포함한 기간별 업무 과부하 계산.
     *
     * 추가 지원 공수는 반올림 전 W01에 합산한다.
     * W03 및 W04 계산 후 최종 응답값을 반올림한다.
     */
    public static PersonLoad computeForPeriod(
            final long personId,
            final LocalDate baseDate,
            final List<TaskInput> personTasks,
            final LocalDate startDate,
            final LocalDate endDate,
            final BigDecimal additionalSupportMd) {

        return computeInDays(
                personId,
                baseDate,
                personTasks,
                analysisDays(baseDate, startDate, endDate),
                additionalSupportMd);
    }

    /**
     * 공식 분석과 시뮬레이션의 공통 계산 함수.
     */
    private static PersonLoad computeInDays(
            final long personId,
            final LocalDate baseDate,
            final List<TaskInput> personTasks,
            final List<LocalDate> analysis,
            final BigDecimal additionalSupportMd) {

        Set<LocalDate> analysisSet =
                Set.copyOf(analysis);

        // W01: 담당자가 맡은 미완료 업무의 W07 합계.
        BigDecimal w01 = BigDecimal.ZERO;

        for (TaskInput task : personTasks) {

            w01 = w01.add(
                    taskDemandInPeriod(
                            personId,
                            task,
                            baseDate,
                            analysisSet));
        }

        /*
         * 지원 인력 시뮬레이션으로 추가된 공수는
         * 소수점 둘째 자리 반올림 전에 합산한다.
         */
        w01 = w01.add(additionalSupportMd);

        // W02: 기간 내 가용 공수 = 영업일 수 × 1MD
        BigDecimal w02 =
                BigDecimal.valueOf(analysis.size());

        // W03: 공수 초과량
        BigDecimal w03 =
                w01.subtract(w02);

        /*
         * W04: 업무 부하율.
         *
         * 반올림하지 않은 W01 값을 사용한다.
         * 가용 공수가 0이면 비율은 산정하지 않는다.
         */
        BigDecimal w04 =
                w02.signum() == 0
                        ? null
                        : w01.multiply(HUNDRED)
                                .divide(
                                        w02,
                                        SCALE,
                                        RoundingMode.HALF_UP);

        // 모든 계산이 끝난 후 최종 응답 정밀도를 적용한다.
        return new PersonLoad(
                w01.setScale(
                        SCALE,
                        RoundingMode.HALF_UP),

                w02,

                w03.setScale(
                        SCALE,
                        RoundingMode.HALF_UP),

                w04);
    }

    /**
     * 개인 공수 내역용 업무별 기간 기여량.
     *
     * 합계 계산과 동일한 W07을 사용하며,
     * 소수점 둘째 자리 반올림 전 값을 반환한다.
     */
    public static BigDecimal taskDemandInPeriod(
            final long personId,
            final TaskInput task,
            final LocalDate baseDate,
            final Set<LocalDate> days) {

        return task.completed()
                || !task.assigneeIds().contains(personId)
                ? BigDecimal.ZERO
                : w07(task, baseDate, days);
    }

    /**
     * W07: 기간 내 업무별 예상 공수.
     *
     * D07 × W06 ÷ W05
     *
     * D07: 잔여 예상 공수
     * W05: 잔여 영업일
     * W06: 분석 기간 내 잔여 영업일
     *
     * 잔여 영업일이 0이면 기준일 다음 첫 영업일이
     * 분석 기간에 포함되는 경우에만 잔여 공수를 반영한다.
     */
    static BigDecimal w07(
            final TaskInput task,
            final LocalDate baseDate,
            final Set<LocalDate> analysisSet) {

        BigDecimal perAssigneeEffort =
                task.assigneeIds().isEmpty()

                        ? BigDecimal.ZERO

                        : task.estimatedMd()
                                .divide(
                                        BigDecimal.valueOf(
                                                task.assigneeIds().size()),
                                        6,
                                        RoundingMode.HALF_UP);

        BigDecimal remaining =
                perAssigneeEffort
                        .multiply(
                                HUNDRED.subtract(
                                        BigDecimal.valueOf(
                                                task.progressPercent())))
                        .divide(
                                HUNDRED,
                                4,
                                RoundingMode.HALF_UP);

        if (remaining.signum() == 0) {

            return BigDecimal.ZERO;
        }

        LocalDate windowStart =
                maxDate(
                        baseDate.plusDays(1),
                        task.startDate());

        List<LocalDate> window =
                DelayIndicators.workdaysBetween(
                        windowStart,
                        task.endDate());

        if (window.isEmpty()) {

            return analysisSet.contains(
                    WorkdayCalendar.nextWorkdayOnOrAfter(
                            baseDate.plusDays(1)))

                    ? remaining

                    : BigDecimal.ZERO;
        }

        long overlap =
                window.stream()
                        .filter(analysisSet::contains)
                        .count();

        return remaining
                .multiply(BigDecimal.valueOf(overlap))
                .divide(
                        BigDecimal.valueOf(window.size()),
                        4,
                        RoundingMode.HALF_UP);
    }

    /**
     * 기본 분석 기간: 기준일 다음 영업일부터 5영업일.
     */
    static List<LocalDate> analysisDays(
            final LocalDate baseDate) {

        List<LocalDate> days = new ArrayList<>();

        for (LocalDate d = baseDate.plusDays(1);

                days.size() < ANALYSIS_WORKDAYS;

                d = d.plusDays(1)) {

            if (WorkdayCalendar.isWorkday(d)) {

                days.add(d);
            }
        }

        return days;
    }

    /**
     * 지정 기간 중 기준일 이후의 영업일만 반환한다.
     */
    public static List<LocalDate> analysisDays(
            final LocalDate baseDate,
            final LocalDate startDate,
            final LocalDate endDate) {

        if (startDate.isAfter(endDate)) {

            throw new IllegalArgumentException(
                    "startDate must not be after endDate");
        }

        final LocalDate start =
                maxDate(
                        baseDate.plusDays(1),
                        startDate);

        if (start.isAfter(endDate)) {

            return List.of();
        }

        return start.datesUntil(endDate.plusDays(1))

                .filter(WorkdayCalendar::isWorkday)

                .toList();
    }

    private static LocalDate maxDate(
            final LocalDate a,
            final LocalDate b) {

        return a.isAfter(b) ? a : b;
    }
}