package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.ChangeType;

/**
 * 기존 리스크 분석 결과를 기반으로
 * 대응 방안 후보를 자동 생성하고 평가한다.
 *
 * 대응 후보는 모두 가상의 변경 조건이다.
 * 실제 업무 및 담당자를 변경하지 않는다.
 */
public final class RiskMitigationCandidateGenerator {

    /**
     * 프로젝트 규모가 커질 때 반복 시뮬레이션
     * 횟수가 무제한 증가하는 것을 방지한다.
     */
    private static final int MAX_EVALUATIONS = 60;

    private static final int MAX_RECOMMENDATIONS = 10;

    private RiskMitigationCandidateGenerator() {
    }

    /**
     * 자동 대응 방안 생성 결과.
     *
     * scoreAvailable: 위험 점수 산정 가능 여부
     * evaluatedCount: 평가한 후보 수
     * searchLimited: 평가 한도 도달 여부
     * recommendations: 검증된 대응 방안 목록
     */
    public record RecommendationResult(
            boolean scoreAvailable,
            int evaluatedCount,
            boolean searchLimited,
            List<RankedResponse> recommendations) {
    }

    /**
     * 자동 대응 방안 생성.
     */
    public static RecommendationResult generate(
            final RiskInput original) {

        if (original == null) {

            throw new IllegalArgumentException(
                    "기준 분석 입력은 필수입니다.");
        }

        final RiskResult before =
                RiskEngine.compute(original);

        // 비교할 위험 점수가 없는 경우 추천하지 않는다.
        if (before.scoreBasis() == null) {

            return new RecommendationResult(
                    false,
                    0,
                    false,
                    List.of());
        }

        final Search search =
                new Search(original);

        // 기준 분석에 포함된 담당자 중
        // 추가 업무를 처리할 여유가 있는 인력.
        final List<PersonLoadResult> availablePersons =
                before.persons()
                        .stream()

                        .filter(person ->
                                !isOverloaded(person))

                        .filter(person ->
                                availableMd(person)
                                        .signum() > 0)

                        .sorted(Comparator

                                .comparing(
                                        RiskMitigationCandidateGenerator::availableMd,
                                        Comparator.reverseOrder())

                                .thenComparingLong(
                                        PersonLoadResult::personId))

                        .toList();

        final List<TaskRiskResult> targets =
                before.tasks()
                        .stream()

                        .filter(task ->
                                task.delayJudgment()
                                        != DelayJudgment.COMPLETED)

                        .sorted(Comparator

                                .comparingInt(
                                        (TaskRiskResult task) ->
                                                impactRank(
                                                        task.impactStatus()))

                                .thenComparingInt(
                                        task ->
                                                delayRank(
                                                        task.delayJudgment()))

                                .thenComparingLong(
                                        TaskRiskResult::taskId))

                        .toList();

        for (TaskRiskResult result : targets) {

            if (search.isLimited()) {
                break;
            }

            final TaskInput task =
                    original.projectTasks()
                            .stream()

                            .filter(item ->
                                    item.id()
                                            == result.taskId())

                            .findFirst()
                            .orElseThrow();

            if (task.completed()
                    || task.assigneeIds().isEmpty()
                    || result.delay().d07().signum() <= 0) {

                continue;
            }

            if (!requiresResponse(
                    task,
                    result,
                    before)) {

                continue;
            }

            final LocalDate start =
                    latest(
                            original.baseDate().plusDays(1),
                            original.analysisPeriod().startDate(),
                            task.startDate());

            final LocalDate end =
                    original.analysisPeriod().endDate();

            // 분석 기간과 겹치지 않는 미래 업무
            if (start.isAfter(end)) {

                continue;
            }

            for (PersonLoadResult helper : availablePersons) {

                if (search.isLimited()) {
                    break;
                }

                // 기존 담당자는 지원 후보에서 제외한다.
                if (task.assigneeIds()
                        .contains(helper.personId())) {

                    continue;
                }

                generateSupport(
                        search,
                        task,
                        result,
                        helper,
                        start,
                        end);

                generateReassignment(
                        search,
                        task,
                        result,
                        helper,
                        start,
                        end);
            }
        }

        final List<RankedResponse> ranked =
                RiskMitigationEvaluator.rank(
                                search.assessments)
                        .stream()
                        .limit(MAX_RECOMMENDATIONS)
                        .toList();

        return new RecommendationResult(
                true,
                search.evaluatedCount,
                search.isLimited(),
                ranked);
    }

    /**
     * 위험 대응 대상 여부.
     */
    private static boolean requiresResponse(
            final TaskInput task,
            final TaskRiskResult result,
            final RiskResult before) {

        boolean delayRisk =
                result.delayJudgment()
                        == DelayJudgment.DELAY_OCCURRED

                || result.delayJudgment()
                        == DelayJudgment.DELAY_RISK

                || result.delayJudgment()
                        == DelayJudgment.PROGRESS_BEHIND;

        boolean impactRisk =
                result.impactStatus()
                        != ImpactStatus.NONE;

        boolean overloaded =
                before.persons()
                        .stream()

                        .filter(person ->
                                task.assigneeIds()
                                        .contains(person.personId()))

                        .anyMatch(
                                RiskMitigationCandidateGenerator::isOverloaded);

        return delayRisk
                || impactRisk
                || overloaded;
    }

    /**
     * 지원 인력 투입 후보를 생성한다.
     */
    private static void generateSupport(
            final Search search,
            final TaskInput task,
            final TaskRiskResult result,
            final PersonLoadResult helper,
            final LocalDate start,
            final LocalDate end) {

        if (search.isLimited()) {
            return;
        }

        final BigDecimal remaining =
                result.delay().d07();

        final BigDecimal shortage =
                result.delay().d09()
                        .max(BigDecimal.ZERO);

        /*
         * 부족 공수가 있으면 부족량만큼,
         * 그 외 위험은 최대 1MD의 지원 효과부터 검토한다.
         */
        final BigDecimal desired =
                shortage.signum() > 0
                        ? shortage
                        : remaining.min(
                                BigDecimal.ONE);

        final LocalDate supportEnd =
                task.endDate().isBefore(start)
                        ? end
                        : earlier(
                                task.endDate(),
                                end);

        for (LocalDate date = start;
                !date.isAfter(supportEnd);
                date = date.plusDays(1)) {

            if (search.isLimited()) {
                return;
            }

            if (!isWorkday(date)) {
                continue;
            }

            final BigDecimal amount =
                    desired

                            .min(remaining)

                            .min(availableMd(helper))

                            .min(BigDecimal.valueOf(
                                    workdays(
                                            date,
                                            supportEnd)))

                            .setScale(
                                    2,
                                    RoundingMode.DOWN);

            if (amount.signum() <= 0) {

                continue;
            }

            final Candidate candidate =
                    new Candidate(

                            "SUPPORT-"
                                    + task.id()
                                    + "-"
                                    + helper.personId()
                                    + "-"
                                    + date,

                            "지원 인력 투입 "
                                    + amount.stripTrailingZeros()
                                            .toPlainString()
                                    + " MD",

                            List.of(
                                    new Change(
                                            ChangeType.SUPPORT,
                                            task.id(),
                                            Set.of(helper.personId()),
                                            amount,
                                            date,
                                            null,
                                            null,
                                            null,
                                            null)));

            /*
             * 실제 지원 가능 여부는 기존 지원 공수
             * 검증 로직으로 확인한다.
             */
            if (search.evaluate(candidate)) {

                // 동일 업무·담당자 조합의
                // 최초 개선 가능 후보만 유지한다.
                return;
            }
        }
    }

    /**
     * 담당자 재배정 후보를 생성한다.
     */
    private static void generateReassignment(
            final Search search,
            final TaskInput task,
            final TaskRiskResult result,
            final PersonLoadResult helper,
            final LocalDate start,
            final LocalDate end) {

        if (search.isLimited()) {
            return;
        }

        // 이미 작업 중인 업무를 자동 재배정하지 않는다.
        if (task.progressPercent() != 0
                || task.assigneeIds().size() != 1) {

            return;
        }

        // 마감이 지났거나 분석 범위를 벗어난 경우 제외
        if (task.endDate().isBefore(start)
                || task.endDate().isAfter(end)) {

            return;
        }

        final BigDecimal remaining =
                result.delay().d07();

        // 지원 인력의 가용 공수 범위 검증
        if (remaining.compareTo(
                availableMd(helper)) > 0) {

            return;
        }

        // 기존 마감 안에 처리할 수 있는지 검토
        if (remaining.compareTo(
                BigDecimal.valueOf(
                        workdays(
                                start,
                                task.endDate()))) > 0) {

            return;
        }

        final Candidate candidate =
                new Candidate(

                        "REASSIGN-"
                                + task.id()
                                + "-"
                                + helper.personId(),

                        "업무 담당자 재배정",

                        List.of(
                                new Change(
                                        ChangeType.ASSIGNEES,
                                        task.id(),
                                        Set.of(helper.personId()),
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null)));

        search.evaluate(candidate);
    }

    /**
     * 후보별 시뮬레이션 실행 상태.
     */
    private static final class Search {

        private final RiskInput original;

        private final List<Assessment> assessments =
                new ArrayList<>();

        private int evaluatedCount;

        private Search(
                final RiskInput original) {

            this.original = original;
        }

        private boolean isLimited() {

            return evaluatedCount
                    >= MAX_EVALUATIONS;
        }

        private boolean evaluate(
                final Candidate candidate) {

            if (isLimited()) {
                return false;
            }

            evaluatedCount++;

            try {

                final Assessment assessment =
                        RiskMitigationEvaluator.evaluate(
                                original,
                                candidate);

                // 위험 감소가 확인된 후보만 선정
                if (assessment.status()
                        != EvaluationStatus.IMPROVED) {

                    return false;
                }

                // 프로젝트 예상 종료가 더 늦어지는
                // 대응 방안은 자동 추천하지 않는다.
                if (assessment.afterExpectedEnd()
                        .isAfter(
                                assessment.beforeExpectedEnd())) {

                    return false;
                }

                assessments.add(assessment);

                return true;

            } catch (IllegalArgumentException ex) {

                // 지원 가능 조건을 만족하지 않는
                // 가상 후보는 제외한다.
                return false;

            } catch (IllegalStateException ex) {

                // 담당자 변경 등으로 계산 순환이 발생한
                // 가상 후보만 제외한다.
                if (ex.getMessage() != null
                        && ex.getMessage()
                                .contains("순환")) {

                    return false;
                }

                throw ex;
            }
        }
    }

    private static boolean isOverloaded(
            final PersonLoadResult person) {

        return person.judgment()
                == OverloadJudge.Judgment.OVERLOAD_RISK;
    }

    /**
     * 분석 기간 내 여유 공수.
     */
    private static BigDecimal availableMd(
            final PersonLoadResult person) {

        return person.w02()
                .subtract(person.w01())
                .max(BigDecimal.ZERO);
    }

    private static int impactRank(
            final ImpactStatus status) {

        return switch (status) {

            case PROJECT_END -> 0;

            case MILESTONE -> 1;

            case SUCCESSOR -> 2;

            case NONE -> 3;
        };
    }

    private static int delayRank(
            final DelayJudgment judgment) {

        return switch (judgment) {

            case DELAY_OCCURRED -> 0;

            case DELAY_RISK -> 1;

            case PROGRESS_BEHIND -> 2;

            default -> 3;
        };
    }

    private static LocalDate latest(
            final LocalDate first,
            final LocalDate second,
            final LocalDate third) {

        LocalDate latest =
                first.isAfter(second)
                        ? first
                        : second;

        return latest.isAfter(third)
                ? latest
                : third;
    }

    private static LocalDate earlier(
            final LocalDate first,
            final LocalDate second) {

        return first.isBefore(second)
                ? first
                : second;
    }

    private static boolean isWorkday(
            final LocalDate date) {

        return date.getDayOfWeek()
                != DayOfWeek.SATURDAY

                && date.getDayOfWeek()
                        != DayOfWeek.SUNDAY;
    }

    private static long workdays(
            final LocalDate start,
            final LocalDate end) {

        long count = 0;

        for (LocalDate date = start;
                !date.isAfter(end);
                date = date.plusDays(1)) {

            if (isWorkday(date)) {
                count++;
            }
        }

        return count;
    }
}