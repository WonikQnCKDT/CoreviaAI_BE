package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.WorkdayCalendar;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

/**
 * 가상 지원 공수 계획.
 *
 * 업무량 보존, 지원자 가용 공수 검증,
 * 영업일별 지원 배정 및 예상 완료일 계산을 담당한다.
 */
public final class RiskSupportPlan {

    private static final BigDecimal ONE_MD =
            BigDecimal.ONE;

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private final List<SupportSlot> slots;

    private RiskSupportPlan(
            final List<SupportSlot> slots) {

        this.slots = List.copyOf(slots);
    }

    /**
     * 지원 담당자의 하루 단위 배정 공수.
     */
    public record SupportSlot(
            long taskId,
            long personId,
            LocalDate date,
            BigDecimal md) {
    }

    /**
     * 지원 담당자의 날짜별 공수 중복을 검증하기 위한 키.
     */
    private record PersonDay(
            long personId,
            LocalDate date) {
    }

    /**
     * 지원 공수를 적용한 예상 완료 결과.
     */
    public record Forecast(
            BigDecimal primaryRemainingMd,
            BigDecimal supportMd,
            LocalDate primaryExpectedEnd,
            LocalDate supportExpectedEnd,
            LocalDate expectedEnd,
            int expectedWorkdays) {
    }

    /**
     * 지원 조건이 없는 계획.
     */
    public static RiskSupportPlan empty() {

        return new RiskSupportPlan(List.of());
    }

    /**
     * 지원 공수 계획 생성 및 검증.
     */
    public static RiskSupportPlan create(
            final RiskInput input,
            final List<SupportAllocation> allocations) {

        if (input == null) {

            throw invalid(
                    "분석 입력은 필수입니다.");
        }

        if (allocations == null
                || allocations.isEmpty()) {

            return empty();
        }

        if (allocations.size() > 30) {

            throw invalid(
                    "지원 조건은 최대 30개까지 지정할 수 있습니다.");
        }

        Map<Long, TaskInput> tasks =
                new HashMap<>();

        for (TaskInput task : input.projectTasks()) {

            tasks.put(task.id(), task);
        }

        Set<Long> eligibleAssignees =
                input.projectTasks()
                        .stream()
                        .flatMap(task ->
                                task.assigneeIds().stream())
                        .collect(Collectors.toSet());

        Map<Long, BigDecimal> supportByTask =
                new HashMap<>();

        Map<PersonDay, BigDecimal> supportByPersonDay =
                new HashMap<>();

        List<SupportSlot> result =
                new ArrayList<>();

        for (SupportAllocation allocation : allocations) {

            if (allocation == null) {

                throw invalid(
                        "지원 조건이 올바르지 않습니다.");
            }

            final TaskInput target =
                    tasks.get(allocation.taskId());

            validateTarget(
                    target,
                    allocation,
                    eligibleAssignees);

            /*
             * 업무의 잔여 공수보다 많은 지원량을
             * 배정하지 않도록 검증한다.
             */
            final BigDecimal totalSupport =
                    supportByTask.merge(
                            target.id(),
                            allocation.md(),
                            BigDecimal::add);

            if (totalSupport.compareTo(
                    remainingMd(target)) > 0) {

                throw invalid(
                        "지원 공수는 업무의 잔여 예상 공수를 "
                        + "초과할 수 없습니다.");
            }

            final LocalDate earliest =
                    allocation.startDate();

            if (!earliest.isAfter(input.baseDate())
                    || earliest.isBefore(target.startDate())) {

                throw invalid(
                        "지원 시작일은 분석 기준일 이후이며 "
                        + "업무 시작일 이후여야 합니다.");
            }

            LocalDate day =
                    WorkdayCalendar.nextWorkdayOnOrAfter(
                            earliest);

            BigDecimal remaining =
                    allocation.md();

            /*
             * 월~금 기준 하루 최대 1MD씩 배정한다.
             */
            while (remaining.signum() > 0) {

                if (day.isBefore(
                        input.analysisPeriod().startDate())
                        || day.isAfter(
                        input.analysisPeriod().endDate())) {

                    throw invalid(
                            "지원 공수는 분석 기간 안에서 "
                            + "배정해야 합니다.");
                }

                final BigDecimal dailySupport =
                        remaining.min(ONE_MD);

                final PersonDay key =
                        new PersonDay(
                                allocation.personId(),
                                day);

                /*
                 * 같은 날에 다른 지원 업무를 동시에
                 * 배정했는지도 함께 확인한다.
                 */
                final BigDecimal allDailySupport =
                        supportByPersonDay.merge(
                                key,
                                dailySupport,
                                BigDecimal::add);

                /*
                 * 지원자의 모든 활성 프로젝트에 대한
                 * 해당 날짜의 배정 공수를 계산한다.
                 */
                final var existingLoad =
                        OverloadIndicators.computeForPeriod(
                                allocation.personId(),
                                input.baseDate(),
                                input.personTasks(),
                                day,
                                day);

                final BigDecimal totalDailyLoad =
                        existingLoad.w01()
                                .add(allDailySupport);

                if (totalDailyLoad.compareTo(
                        ONE_MD) > 0) {

                    throw invalid(
                            "지원 담당자의 일별 가용 공수를 "
                            + "초과했습니다. 날짜: " + day);
                }

                result.add(
                        new SupportSlot(
                                target.id(),
                                allocation.personId(),
                                day,
                                dailySupport));

                remaining =
                        remaining.subtract(
                                dailySupport);

                day =
                        WorkdayCalendar.nextWorkdayOnOrAfter(
                                day.plusDays(1));
            }
        }

        return new RiskSupportPlan(result);
    }

    /**
     * 업무 및 지원 담당자 유효성 검증.
     */
    private static void validateTarget(
            final TaskInput target,
            final SupportAllocation allocation,
            final Set<Long> eligibleAssignees) {

        if (target == null
                || target.completed()
                || target.progressPercent() == 100) {

            throw invalid(
                    "진행 가능한 지원 대상 업무가 필요합니다.");
        }

        if (target.assigneeIds().isEmpty()) {

            throw invalid(
                    "기존 담당자가 없는 업무는 "
                    + "먼저 담당자를 배정해야 합니다.");
        }

        if (!eligibleAssignees.contains(
                allocation.personId())) {

            throw invalid(
                    "기준 분석에 포함된 담당자만 "
                    + "지원 인력으로 지정할 수 있습니다.");
        }

        if (target.assigneeIds().contains(
                allocation.personId())) {

            throw invalid(
                    "기존 업무 담당자를 추가 지원 인력으로 "
                    + "중복 지정할 수 없습니다.");
        }
    }

    /**
     * 기존 D07과 동일한 잔여 예상 공수 계산.
     */
    public static BigDecimal remainingMd(
            final TaskInput task) {

        if (task.completed()) {

            return BigDecimal.ZERO;
        }

        return task.estimatedMd()
                .multiply(
                        HUNDRED.subtract(
                                BigDecimal.valueOf(
                                        task.progressPercent())))
                .divide(
                        HUNDRED,
                        2,
                        RoundingMode.HALF_UP);
    }

    public List<SupportSlot> slots() {

        return slots;
    }

    /**
     * 특정 업무에 배정된 지원 공수 합계.
     */
    public BigDecimal supportMdForTask(
            final long taskId) {

        return slots.stream()
                .filter(slot ->
                        slot.taskId() == taskId)
                .map(SupportSlot::md)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add);
    }

    /**
     * 해당 업무의 계획 기간에 포함되는 지원 공수.
     *
     * D08 잔여 가용 공수 계산에 사용한다.
     */
    public BigDecimal supportMdForTaskInPeriod(
            final long taskId,
            final LocalDate start,
            final LocalDate end) {

        return slots.stream()
                .filter(slot ->
                        slot.taskId() == taskId)
                .filter(slot ->
                        !slot.date().isBefore(start)
                                && !slot.date().isAfter(end))
                .map(SupportSlot::md)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add);
    }

    /**
     * 지원 담당자의 기간 내 추가 필요 공수.
     * W01 계산에 사용한다.
     */
    public BigDecimal supportMdForPersonInPeriod(
            final long personId,
            final LocalDate start,
            final LocalDate end) {

        return slots.stream()
                .filter(slot ->
                        slot.personId() == personId)
                .filter(slot ->
                        !slot.date().isBefore(start)
                                && !slot.date().isAfter(end))
                .map(SupportSlot::md)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add);
    }

    /**
     * 기존 담당자가 직접 수행해야 할 잔여 공수.
     */
    public BigDecimal primaryRemainingMd(
            final TaskInput task) {

        return remainingMd(task)
                .subtract(
                        supportMdForTask(task.id()));
    }

    /**
     * 지원 공수를 반영한 예상 완료일.
     *
     * 기존 담당자는 하루 1MD로 작업한다.
     * 지원 담당자는 지정된 영업일에 공수를 수행한다.
     * 양쪽 작업이 모두 완료된 날을 예상 완료일로 본다.
     *
     * expectedStart는 기존 선후행 관계를 반영한
     * 엔진의 예상 업무 시작일이다.
     */
    public Forecast forecast(
            final TaskInput task,
            final LocalDate expectedStart,
            final LocalDate baseDate) {

        if (expectedStart == null
                || baseDate == null
                || !expectedStart.isAfter(baseDate)) {

            throw invalid(
                    "업무 예상 시작일이 올바르지 않습니다.");
        }

        final List<SupportSlot> taskSlots =
                slots.stream()
                        .filter(slot ->
                                slot.taskId() == task.id())
                        .toList();

        /*
         * 선행 업무 또는 담당자 일정 때문에
         * 실제 예상 시작일이 밀렸다면 기존에 설정한
         * 지원 조건을 그대로 수행할 수 없다.
         */
        if (taskSlots.stream().anyMatch(slot ->
                slot.date().isBefore(expectedStart))) {

            throw invalid(
                    "지원 시작일이 업무 예상 시작일보다 "
                    + "빠릅니다. 선행 업무 일정을 확인해 주세요.");
        }

        final BigDecimal support =
                supportMdForTask(task.id());

        final BigDecimal primaryRemaining =
                primaryRemainingMd(task);

        if (primaryRemaining.signum() < 0) {

            throw invalid(
                    "지원 공수가 잔여 예상 공수를 초과합니다.");
        }

        final int primaryDays =
                primaryRemaining
                        .setScale(
                                0,
                                RoundingMode.CEILING)
                        .intValueExact();

        final LocalDate primaryFinish =
                primaryDays == 0
                        ? baseDate
                        : WorkdayCalendar.nthWorkdayFrom(
                                expectedStart,
                                primaryDays);

        final LocalDate supportFinish =
                taskSlots.stream()
                        .map(SupportSlot::date)
                        .max(LocalDate::compareTo)
                        .orElse(null);

        final LocalDate expectedFinish =
                supportFinish != null
                        && supportFinish.isAfter(primaryFinish)
                        ? supportFinish
                        : primaryFinish;

        final int duration =
                WorkdayCalendar.countWorkdays(
                        expectedStart,
                        expectedFinish);

        return new Forecast(
                primaryRemaining,
                support,
                primaryFinish,
                supportFinish,
                expectedFinish,
                duration);
    }

    private static IllegalArgumentException invalid(
            final String message) {

        return new IllegalArgumentException(message);
    }
}