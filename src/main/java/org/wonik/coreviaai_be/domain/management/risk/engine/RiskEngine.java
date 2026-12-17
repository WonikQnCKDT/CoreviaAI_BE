package org.wonik.coreviaai_be.domain.management.risk.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayValues;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.ImpactIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSupportPlan;

/**
 * AI 리스크 분석 엔진.
 *
 * 일정 지연, 업무 과부하, 일정 영향도 및
 * 프로젝트 종합 위험 점수를 계산한다.
 */
public final class RiskEngine {

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private RiskEngine() {
    }

    /**
     * 기존 일반 리스크 분석.
     */
    public static RiskResult compute(
            final RiskInput input) {

        return compute(input, List.of());
    }

    /**
     * 가상의 추가 지원 공수를 반영한 리스크 분석.
     */
    public static RiskResult compute(
            final RiskInput input,
            final List<SupportAllocation> supportAllocations) {

        final RiskSupportPlan support =
                RiskSupportPlan.create(
                        input,
                        supportAllocations);

        /*
         * 1. 일정 지연 지표 계산
         */
        Map<Long, DelayValues> delays =
                new LinkedHashMap<>();

        for (TaskInput task : input.projectTasks()) {

            DelayValues delay =
                    DelayIndicators.compute(
                            task,
                            input.baseDate(),
                            input.projectTasks());

            delays.put(
                    task.id(),
                    applySupportToDelay(
                            input,
                            task,
                            delay,
                            support));
        }

        /*
         * 2. 일정 영향도 계산
         */
        ImpactIndicators.Summary impact =
                ImpactIndicators.compute(
                        input,
                        delays,
                        support);

        /*
         * 3. 업무별 판정
         */
        List<TaskRiskResult> taskResults =
                new ArrayList<>(
                        input.projectTasks().size());

        for (TaskInput task : input.projectTasks()) {

            DelayValues delay =
                    delays.get(task.id());

            var delayJudgment =
                    DelayJudge.judge(
                            delay,
                            task.completed(),
                            task.progressPercent());

            var impactValues =
                    impact.byTask().get(task.id());

            var impactStatus =
                    ImpactJudge.judge(impactValues);

            var impactCause =
                    ImpactJudge.cause(impactValues);

            taskResults.add(
                    new TaskRiskResult(
                            task.id(),
                            delay,
                            delayJudgment,
                            impactValues,
                            impactStatus,
                            impactCause));
        }

        /*
         * 4. 담당자별 과부하 계산
         *
         * 기존 담당자의 잔여 업무량에서 지원 공수를 분리한다.
         * 지원 담당자에게는 분담한 공수를 추가한다.
         */
        TreeSet<Long> assignees =
                new TreeSet<>();

        for (TaskInput task : input.projectTasks()) {

            assignees.addAll(
                    task.assigneeIds());
        }

        for (var slot : support.slots()) {

            assignees.add(slot.personId());
        }

        List<TaskInput> adjustedPersonTasks =
                supportAdjustedPersonTasks(
                        input,
                        support);

        List<PersonLoadResult> persons =
                new ArrayList<>(assignees.size());

        for (Long personId : assignees) {

            final var originalLoad =
                    OverloadIndicators.computeForPeriod(
                            personId,
                            input.baseDate(),
                            adjustedPersonTasks,
                            input.analysisPeriod().startDate(),
                            input.analysisPeriod().endDate());

            BigDecimal additionalSupport =
                    support.supportMdForPersonInPeriod(
                            personId,
                            input.analysisPeriod().startDate(),
                            input.analysisPeriod().endDate());

            BigDecimal w01 =
                    originalLoad.w01()
                            .add(additionalSupport);

            BigDecimal w02 =
                    originalLoad.w02();

            BigDecimal w03 =
                    w01.subtract(w02);

            BigDecimal w04 =
                    w02.signum() == 0
                            ? null
                            : w01.multiply(HUNDRED)
                                    .divide(
                                            w02,
                                            2,
                                            RoundingMode.HALF_UP);

            persons.add(
                    new PersonLoadResult(
                            personId,
                            w01,
                            w02,
                            w03,
                            w04,
                            OverloadJudge.judge(w03)));
        }

        /*
         * 5. 종합 위험 점수 계산
         */
        RiskScoreBasis scoreBasis =
                RiskScoreBasis.calculate(
                        input,
                        impact,
                        taskResults,
                        persons);

        return new RiskResult(
                input.projectId(),
                input.baseDate(),
                input.projectPlannedEnd(),
                impact.projectExpectedEnd(),
                impact.projectDelayDays(),
                taskResults,
                persons,
                scoreBasis);
    }

    /**
     * 지원 공수를 D08 잔여 가용 공수에 반영한다.
     * D07 잔여 예상 공수는 변경하지 않는다.
     */
    private static DelayValues applySupportToDelay(
            final RiskInput input,
            final TaskInput task,
            final DelayValues original,
            final RiskSupportPlan support) {

        BigDecimal additional =
                support.supportMdForTaskInPeriod(
                        task.id(),
                        input.baseDate().plusDays(1),
                        task.endDate());

        if (additional.signum() == 0) {

            return original;
        }

        BigDecimal d08 =
                original.d08().add(additional);

        BigDecimal d09 =
                original.d07().subtract(d08);

        boolean zeroCapacity =
                d08.signum() == 0;

        BigDecimal d10 =
                zeroCapacity
                        ? null
                        : original.d07()
                                .multiply(HUNDRED)
                                .divide(
                                        d08,
                                        2,
                                        RoundingMode.HALF_UP);

        if (zeroCapacity
                && original.d07().signum() == 0) {

            d10 = BigDecimal.ZERO.setScale(2);

            zeroCapacity = false;
        }

        return new DelayValues(
                original.d01(),
                original.d02(),
                original.d03(),
                original.d04(),
                original.d05(),
                original.d06(),
                original.d07(),
                d08,
                d09,
                d10,
                zeroCapacity,
                original.d11());
    }

    /**
     * 과부하 계산용 입력만 가상으로 변환한다.
     *
     * 지원 대상 업무의 기존 담당자 공수에서
     * 지원 공수를 분리한다.
     *
     * 일정 지연과 일정 영향도 계산에 사용하는
     * 원본 업무 예상 공수는 변경하지 않는다.
     */
    private static List<TaskInput> supportAdjustedPersonTasks(
            final RiskInput input,
            final RiskSupportPlan support) {

        if (support.slots().isEmpty()) {

            return input.personTasks();
        }

        List<TaskInput> result =
                new ArrayList<>();

        for (TaskInput task : input.personTasks()) {

            BigDecimal supportMd =
                    task.projectId() == input.projectId()
                            ? support.supportMdForTask(
                                    task.id())
                            : BigDecimal.ZERO;

            if (supportMd.signum() == 0) {

                result.add(task);

                continue;
            }

            final BigDecimal primaryRemaining =
                    support.primaryRemainingMd(task);

            /*
             * W 지표 계산용 가상 업무는
             * 기존 담당자가 실제로 분담해야 하는
             * 잔여량을 예상 공수로 사용한다.
             */
            result.add(
                    new TaskInput(
                            task.id(),
                            task.projectId(),
                            task.assigneeIds(),
                            task.startDate(),
                            task.endDate(),
                            primaryRemaining,
                            0,
                            primaryRemaining.signum() == 0));
        }

        return List.copyOf(result);
    }
}