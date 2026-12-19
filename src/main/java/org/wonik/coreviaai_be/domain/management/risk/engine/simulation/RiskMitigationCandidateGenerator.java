package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.function.ToIntFunction;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;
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

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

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
            List<RankedResponse> recommendations,
            Diagnostics diagnostics) {
    }

    public record Diagnostics(int availableHelperCount, int eligibleTaskCount,
            int evaluatedCount, int invalidCount, int noImprovementCount,
            int laterEndCount, int overloadTransferCount, int acceptedCount,
            boolean searchLimited, Map<RejectionReason, Integer> invalidReasons) {
        public Diagnostics { invalidReasons = Map.copyOf(invalidReasons); }
        public static Diagnostics empty() {
            return new Diagnostics(0, 0, 0, 0, 0, 0, 0, 0, false, Map.of());
        }
    }

    public enum RejectionReason {
        DAILY_CAPACITY("일별 가용 공수 초과"),
        BEFORE_EXPECTED_START("예상 시작일 이전 지원"),
        OUTSIDE_ANALYSIS_PERIOD("분석 기간 초과"),
        SCHEDULE_CONFLICT("기존 업무와 지원 일정 충돌"),
        EXCEEDS_REMAINING_EFFORT("잔여 공수 초과"),
        BEFORE_ALLOWED_START("분석 기준일 또는 계획 시작일 조건 불충족"),
        INVALID_TARGET("지원 대상 업무 조건 불충족"),
        INVALID_ASSIGNEE("지원 인력 자격 조건 불충족"),
        DUPLICATE_ASSIGNEE("기존 담당자 중복 지원"),
        CYCLE("선후행 순환"),
        OTHER_CONSTRAINT("기타 제약 (세부 사유 미분류)");

        private final String label;
        RejectionReason(String label) { this.label = label; }
        public String label() { return label; }
    }

    // Only known constraint categories are exposed; never expose exception text or IDs.
    static RejectionReason classify(String message) {
        if (message == null) return RejectionReason.OTHER_CONSTRAINT;
        if (message.startsWith("지원 담당자의 일별 가용 공수")) return RejectionReason.DAILY_CAPACITY;
        if (message.startsWith("지원 시작일이 업무 예상 시작일보다")) return RejectionReason.BEFORE_EXPECTED_START;
        if (message.startsWith("지원 공수는 분석 기간 안에서")) return RejectionReason.OUTSIDE_ANALYSIS_PERIOD;
        if (message.startsWith("지원 담당자의 예상 업무 일정과")) return RejectionReason.SCHEDULE_CONFLICT;
        if (message.startsWith("지원 공수는 업무의 잔여 예상 공수를")
                || message.startsWith("지원 공수가 잔여 예상 공수를")) return RejectionReason.EXCEEDS_REMAINING_EFFORT;
        if (message.startsWith("지원 시작일은 분석 기준일 이후")) return RejectionReason.BEFORE_ALLOWED_START;
        if (message.startsWith("진행 가능한 지원 대상 업무") || message.startsWith("기존 담당자가 없는 업무는")
                || message.startsWith("완료된 업무는 가상 변경 대상")) return RejectionReason.INVALID_TARGET;
        if (message.startsWith("기준 분석에 포함된 담당자만")) return RejectionReason.INVALID_ASSIGNEE;
        if (message.startsWith("기존 업무 담당자를 추가 지원 인력으로")) return RejectionReason.DUPLICATE_ASSIGNEE;
        return RejectionReason.OTHER_CONSTRAINT;
    }

    /** Check all measured people, not only the recipient or aggregate headcount. */
    public static boolean introducesOverload(RiskResult before, RiskResult after) {
        Set<Long> previouslyOverloaded = before.persons().stream()
                .filter(RiskMitigationCandidateGenerator::isOverloaded)
                .map(PersonLoadResult::personId).collect(java.util.stream.Collectors.toSet());
        return after.persons().stream().filter(RiskMitigationCandidateGenerator::isOverloaded)
                .anyMatch(person -> !previouslyOverloaded.contains(person.personId()));
    }

    /**
     * 자동 대응 방안 생성.
     */
    public static RecommendationResult generate(
            final RiskInput original) {

        return generate(original, id -> true, candidate -> 0);
    }

    /** Current membership and role information are supplied by the application service. */
    public static RecommendationResult generate(RiskInput original, LongPredicate eligibleHelper,
            ToIntFunction<Candidate> roleRank) {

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
                    List.of(), Diagnostics.empty());
        }

        final Search search =
                new Search(original);

        // 기준 분석에 포함된 담당자 중
        // 추가 업무를 처리할 여유가 있는 인력.
        final List<PersonLoadResult> availablePersons =
                before.persons()
                        .stream()

                        .filter(person -> eligibleHelper.test(person.personId()))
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

                                .thenComparing(Comparator.comparingInt(
                                        (TaskRiskResult task) -> task.impact().i14()).reversed())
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

            search.eligibleTaskCount++;
            for (PersonLoadResult helper : availablePersons) {

                if (search.isLimited()) {
                    break;
                }

                // 기존 담당자는 지원 후보에서 제외한다.
                if (task.assigneeIds()
                        .contains(helper.personId())) {

                    continue;
                }

                if (!generateSupport(search, task, result, helper, start, end)) {
                    search.deferred.add(new SupportTarget(task, result, helper, start, end));
                }

                generateReassignment(
                        search,
                        task,
                        result,
                        helper,
                        start,
                        end);
            }
        }

        // Preserve the original candidate search first. Use only the remaining
        // evaluation budget for flexible daily slots on previously unsuccessful pairs.
        for (SupportTarget target : search.deferred) {
            if (search.isLimited()) break;
            generateDailySupport(search, target);
        }

        final List<RankedResponse> ranked =
                RiskMitigationEvaluator.rank(
                                search.assessments,
                                Comparator.comparingInt((Assessment a) -> search.quality.get(a.candidate().candidateId()).overloaded())
                                        .thenComparing(a -> search.quality.get(a.candidate().candidateId()).peak(),
                                                Comparator.nullsLast(Comparator.naturalOrder()))
                                        .thenComparing(a -> search.quality.get(a.candidate().candidateId()).excess())
                                        .thenComparingInt(a -> roleRank.applyAsInt(a.candidate())))
                        .stream()
                        .limit(MAX_RECOMMENDATIONS)
                        .toList();

        return new RecommendationResult(
                true,
                search.evaluatedCount,
                search.isLimited(),
                ranked,
                new Diagnostics(availablePersons.size(), search.eligibleTaskCount, search.evaluatedCount,
                        search.invalidCount, search.noImprovementCount, search.laterEndCount,
                        search.overloadTransferCount, search.assessments.size(), search.isLimited(), search.invalidReasons));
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
    private static boolean generateSupport(
            final Search search,
            final TaskInput task,
            final TaskRiskResult result,
            final PersonLoadResult helper,
            final LocalDate start,
            final LocalDate end) {

        if (search.isLimited()) {
            return false;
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
                return false;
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
                return true;
            }
        }
        return false;
    }

    private record SupportTarget(TaskInput task, TaskRiskResult result,
                                 PersonLoadResult helper, LocalDate start, LocalDate end) {}

    /**
     * Explicit daily SUPPORT slots reuse persisted change semantics:
     * one date, one helper, no more than that date's free MD.
     * Do not change existing multi-day SUPPORT behavior or approved work.
     */
    private static void generateDailySupport(Search search, SupportTarget target) {
        var task = target.task();
        var helper = target.helper();
        BigDecimal remaining = target.result().delay().d07();
        BigDecimal shortage = target.result().delay().d09().max(BigDecimal.ZERO);
        BigDecimal desired = (shortage.signum() > 0 ? shortage : remaining.min(BigDecimal.ONE))
                .min(remaining).min(availableMd(helper)).setScale(2, RoundingMode.DOWN);
        LocalDate supportEnd = task.endDate().isBefore(target.start())
                ? target.end() : earlier(task.endDate(), target.end());

        // Cache the exact same underlying W07 demand for each helper/day.
        var calendar = new ArrayList<Change>();
        for (LocalDate date = target.start(); !date.isAfter(supportEnd); date = date.plusDays(1)) {
            if (!isWorkday(date)) continue;
            LocalDate day = date;
            BigDecimal free = search.dailyCapacity.computeIfAbsent(new PersonDay(helper.personId(), day),
                    key -> dailyCapacity(search.original, key.personId(), key.day()));
            if (free.signum() > 0) {
                calendar.add(new Change(ChangeType.SUPPORT, task.id(), Set.of(helper.personId()),
                        free, day, null, null, null, null));
            }
        }

        // Try later starting slots as well; the existing simulation verifies expected
        // start, cumulative MD, capacity and end-date effects. At most 15 changes so
        // two such candidates still fit the existing 30-change combination/API limit.
        for (int i = 0; i < calendar.size() && !search.isLimited(); i++) {
            BigDecimal left = desired;
            List<Change> slots = new ArrayList<>();
            for (int j = i; j < calendar.size() && left.signum() > 0 && slots.size() < 15; j++) {
                var free = calendar.get(j);
                BigDecimal md = left.min(free.estimatedMd());
                slots.add(new Change(ChangeType.SUPPORT, task.id(), Set.of(helper.personId()),
                        md, free.startDate(), null, null, null, null));
                left = left.subtract(md);
            }
            if (slots.isEmpty() || !search.attempted.add(List.copyOf(slots))) continue;
            BigDecimal total = desired.subtract(left);
            var candidate = new Candidate("DAILY-SUPPORT-" + task.id() + "-" + helper.personId()
                    + "-" + slots.get(0).startDate(), "일별 여유 공수 지원 "
                    + total.stripTrailingZeros().toPlainString() + " MD", slots);
            if (search.evaluate(candidate)) return;
        }
    }

    private record PersonDay(long personId, LocalDate day) {}

    static BigDecimal dailyCapacity(RiskInput input, long helper, LocalDate day) {
        BigDecimal demand = input.personTasks().stream()
                .map(task -> OverloadIndicators.taskDemandInPeriod(helper, task, input.baseDate(), Set.of(day)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return BigDecimal.ONE.subtract(demand).max(BigDecimal.ZERO).min(BigDecimal.ONE)
                .setScale(2, RoundingMode.DOWN);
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

        private final List<SupportTarget> deferred = new ArrayList<>();
        private final Map<PersonDay, BigDecimal> dailyCapacity = new HashMap<>();
        private final Set<List<Change>> attempted = new java.util.HashSet<>();
        private int evaluatedCount, eligibleTaskCount, invalidCount, noImprovementCount,
                laterEndCount, overloadTransferCount;
        private final Map<String, Quality> quality = new HashMap<>();
        private final Map<RejectionReason, Integer> invalidReasons = new java.util.EnumMap<>(RejectionReason.class);

        private void reject(RejectionReason reason) {
            invalidCount++;
            invalidReasons.merge(reason, 1, Integer::sum);
        }

        private record Quality(int overloaded, BigDecimal peak, BigDecimal excess) {}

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

            attempted.add(candidate.changes());
            evaluatedCount++;

            try {

                final var evaluation = RiskSimulationEngine.evaluate(original, candidate.changes());
                final Assessment assessment = RiskMitigationEvaluator.assess(candidate, evaluation);

                // 위험 감소가 확인된 후보만 선정
                if (assessment.status()
                        != EvaluationStatus.IMPROVED) {

                    noImprovementCount++;
                    return false;
                }

                // 프로젝트 예상 종료가 더 늦어지는
                // 대응 방안은 자동 추천하지 않는다.
                if (assessment.afterExpectedEnd()
                        .isAfter(
                                assessment.beforeExpectedEnd())) {

                    laterEndCount++;
                    return false;
                }

                if (introducesOverload(evaluation.before(), evaluation.after())) {
                    overloadTransferCount++;
                    return false;
                }
                var persons = evaluation.after().persons();
                quality.put(candidate.candidateId(), new Quality(
                        (int) persons.stream().filter(RiskMitigationCandidateGenerator::isOverloaded).count(),
                        persons.stream().map(PersonLoadResult::w04).filter(java.util.Objects::nonNull)
                                .max(BigDecimal::compareTo).orElse(null),
                        persons.stream().map(PersonLoadResult::w03).filter(java.util.Objects::nonNull)
                                .filter(v -> v.signum() > 0).reduce(BigDecimal.ZERO, BigDecimal::add)));
                assessments.add(assessment);

                return true;

            } catch (IllegalArgumentException ex) {

                // 지원 가능 조건을 만족하지 않는
                // 가상 후보는 제외한다.
                reject(classify(ex.getMessage()));
                return false;

            } catch (IllegalStateException ex) {

                // 담당자 변경 등으로 계산 순환이 발생한
                // 가상 후보만 제외한다.
                if (ex.getMessage() != null
                        && ex.getMessage()
                                .contains("순환")) {

                    reject(RejectionReason.CYCLE);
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