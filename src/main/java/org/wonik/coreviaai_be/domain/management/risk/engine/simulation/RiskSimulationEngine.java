package org.wonik.coreviaai_be.domain.management.risk.engine.simulation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.SupportAllocation;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;

/**
 * 리스크 개선 가상 시뮬레이션.
 *
 * 실제 WBS, 기준 계획, 기존 분석 결과를 변경하지 않는다.
 * 새로운 엔진 입력과 가상 지원 조건을 생성하여
 * 동일한 RiskEngine으로 재계산한다.
 */
public final class RiskSimulationEngine {

    private static final int MAX_CHANGES = 30;

    private static final BigDecimal MAX_EFFORT_MD =
            new BigDecimal("3650");

    private RiskSimulationEngine() {
    }

    /**
     * 지원하는 가상 변경 유형.
     */
    public enum ChangeType {

        ASSIGNEES,
        ESTIMATED_MD,
        TASK_DATES,
        PROGRESS,
        PREDECESSORS,
        ADD_TASK,
        PROJECT_END,
        SUPPORT
    }

    /**
     * 시뮬레이션 변경 조건.
     *
     * SUPPORT:
     * taskId = 지원 대상 업무 ID
     * assigneeIds = 지원 담당자 ID 1명
     * estimatedMd = 지원 공수
     * startDate = 지원 시작일
     *
     * 신규 가상 업무는 음수 ID를 사용한다.
     */
    public record Change(
            ChangeType type,
            Long taskId,
            Set<Long> assigneeIds,
            BigDecimal estimatedMd,
            LocalDate startDate,
            LocalDate endDate,
            Integer progressPercent,
            Set<Long> predecessorIds,
            String taskName) {

        public Change {

            if (assigneeIds != null) {
                assigneeIds = Set.copyOf(assigneeIds);
            }

            if (predecessorIds != null) {
                predecessorIds =
                        Set.copyOf(predecessorIds);
            }
        }
    }

    /**
     * 엔진 내부 시뮬레이션 결과.
     * changedInput은 API에서 직접 노출하지 않는다.
     */
    public record Evaluation(
            RiskInput changedInput,
            RiskResult before,
            RiskResult after,
            BigDecimal riskReduction) {
    }

    /**
     * 변경 전후 프로젝트 분석 결과 계산.
     */
    public static Evaluation evaluate(
            final RiskInput original,
            final List<Change> changes) {

        if (original == null) {
            throw invalid(
                    "기준 분석 입력이 필요합니다.");
        }

        if (changes == null
                || changes.isEmpty()
                || changes.size() > MAX_CHANGES) {

            throw invalid(
                    "변경 조건은 1개 이상 30개 이하여야 합니다.");
        }

        // 일반 가상 변경 조건 먼저 적용
        final RiskInput changed =
                apply(original, changes);

        // 지원 공수는 별도 입력으로 구성
        final List<SupportAllocation> supportAllocations =
                extractSupportAllocations(changes);

        // 변경 전에는 지원 공수를 적용하지 않는다.
        final RiskResult before =
                RiskEngine.compute(original);

        // 변경 후에는 일반 변경과 지원 공수를 함께 적용한다.
        final RiskResult after =
                RiskEngine.compute(
                        changed,
                        supportAllocations);

        final BigDecimal reduction =
                calculateReduction(before, after);

        return new Evaluation(
                changed,
                before,
                after,
                reduction);
    }

    /**
     * SUPPORT 변경 조건을 지원 공수 입력으로 변환한다.
     *
     * 지원 공수는 업무 예상 공수 자체를 변경하지 않는다.
     * 지원 대상과 가용 공수 검증은 기존 RiskEngine과
     * RiskSupportPlan에서 수행한다.
     */
    private static List<SupportAllocation> extractSupportAllocations(
            final List<Change> changes) {

        List<SupportAllocation> allocations =
                new ArrayList<>();

        for (Change change : changes) {

            if (change.type() != ChangeType.SUPPORT) {
                continue;
            }

            if (change.taskId() == null
                    || change.taskId() == 0L) {

                throw invalid(
                        "지원 대상 업무를 지정해야 합니다.");
            }

            if (change.assigneeIds() == null
                    || change.assigneeIds().size() != 1) {

                throw invalid(
                        "지원 조건에는 담당자 한 명을 지정해야 합니다.");
            }

            if (change.estimatedMd() == null
                    || change.estimatedMd().signum() <= 0) {

                throw invalid(
                        "지원 공수는 0보다 커야 합니다.");
            }

            if (change.startDate() == null) {

                throw invalid(
                        "지원 시작일을 지정해야 합니다.");
            }

            long supporterId =
                    change.assigneeIds()
                            .iterator()
                            .next();

            allocations.add(
                    new SupportAllocation(
                            change.taskId(),
                            supporterId,
                            change.startDate(),
                            change.estimatedMd()));
        }

        return List.copyOf(allocations);
    }

    /**
     * 일반 가상 변경 조건을 적용한 새로운 입력 생성.
     */
    private static RiskInput apply(
            final RiskInput original,
            final List<Change> changes) {

        Map<Long, TaskInput> tasks =
                new LinkedHashMap<>();

        for (TaskInput task : original.projectTasks()) {
            tasks.put(task.id(), task);
        }

        List<DependencyInput> dependencies =
                new ArrayList<>(original.dependencies());

        Set<Long> eligibleAssignees =
                original.projectTasks()
                        .stream()
                        .flatMap(task ->
                                task.assigneeIds().stream())
                        .collect(
                                Collectors.toUnmodifiableSet());

        LocalDate projectEnd =
                original.projectPlannedEnd();

        for (Change change : changes) {

            if (change == null || change.type() == null) {

                throw invalid(
                        "변경 유형은 필수입니다.");
            }

            /*
             * SUPPORT는 담당자 변경 및 예상 공수 변경과 다르다.
             * 일반 조건을 모두 적용한 후 별도로 계산한다.
             */
            if (change.type() == ChangeType.SUPPORT) {
                continue;
            }

            if (change.type() == ChangeType.PROJECT_END) {

                validateDate(
                        change.endDate(),
                        original.baseDate());

                projectEnd = change.endDate();

                continue;
            }

            if (change.type() == ChangeType.ADD_TASK) {

                addTask(
                        original,
                        tasks,
                        dependencies,
                        eligibleAssignees,
                        change);

                continue;
            }

            final TaskInput target =
                    tasks.get(change.taskId());

            if (target == null) {

                throw invalid(
                        "분석 대상 업무를 찾을 수 없습니다.");
            }

            if (target.completed()) {

                throw invalid(
                        "완료된 업무는 가상 변경 대상에서 제외합니다.");
            }

            switch (change.type()) {

                case ASSIGNEES -> {

                    validateAssignees(
                            change.assigneeIds(),
                            eligibleAssignees);

                    tasks.put(
                            target.id(),
                            copyTask(
                                    target,
                                    change.assigneeIds(),
                                    target.startDate(),
                                    target.endDate(),
                                    target.estimatedMd(),
                                    target.progressPercent()));
                }

                case ESTIMATED_MD -> {

                    validateEffort(
                            change.estimatedMd());

                    tasks.put(
                            target.id(),
                            copyTask(
                                    target,
                                    target.assigneeIds(),
                                    target.startDate(),
                                    target.endDate(),
                                    change.estimatedMd(),
                                    target.progressPercent()));
                }

                case TASK_DATES -> {

                    LocalDate start =
                            change.startDate() == null
                                    ? target.startDate()
                                    : change.startDate();

                    LocalDate end =
                            change.endDate() == null
                                    ? target.endDate()
                                    : change.endDate();

                    validateDates(
                            start,
                            end,
                            original.baseDate());

                    tasks.put(
                            target.id(),
                            copyTask(
                                    target,
                                    target.assigneeIds(),
                                    start,
                                    end,
                                    target.estimatedMd(),
                                    target.progressPercent()));
                }

                case PROGRESS -> {

                    Integer progress =
                            change.progressPercent();

                    if (progress == null
                            || progress < 0
                            || progress > 100) {

                        throw invalid(
                                "진척률은 0~100 사이여야 합니다.");
                    }

                    tasks.put(
                            target.id(),
                            copyTask(
                                    target,
                                    target.assigneeIds(),
                                    target.startDate(),
                                    target.endDate(),
                                    target.estimatedMd(),
                                    progress));
                }

                case PREDECESSORS -> {

                    replacePredecessors(
                            tasks,
                            dependencies,
                            target.id(),
                            change.predecessorIds());
                }

                default -> throw invalid(
                        "지원하지 않는 변경 유형입니다.");
            }
        }

        List<TaskInput> changedProjectTasks =
                List.copyOf(tasks.values());

        /*
         * 다른 프로젝트에 배정된 업무 데이터는 유지한다.
         * 분석 대상 프로젝트의 업무만 가상 조건으로 교체한다.
         */
        List<TaskInput> changedPersonTasks =
                new ArrayList<>();

        for (TaskInput task : original.personTasks()) {

            if (task.projectId() != original.projectId()) {
                changedPersonTasks.add(task);
            }
        }

        changedPersonTasks.addAll(changedProjectTasks);

        return new RiskInput(
                original.projectId(),
                projectEnd,
                original.baseDate(),
                changedProjectTasks,
                changedPersonTasks,
                dependencies,
                original.milestones(),
                original.approvedPlan(),
                original.analysisPeriod());
    }

    /**
     * 신규 가상 업무 추가.
     */
    private static void addTask(
            final RiskInput original,
            final Map<Long, TaskInput> tasks,
            final List<DependencyInput> dependencies,
            final Set<Long> eligibleAssignees,
            final Change change) {

        if (change.taskId() == null
                || change.taskId() >= 0
                || tasks.containsKey(change.taskId())) {

            throw invalid(
                    "신규 가상 업무 ID는 중복되지 않는 음수여야 합니다.");
        }

        if (change.taskName() == null
                || change.taskName().isBlank()
                || change.taskName().length() > 200) {

            throw invalid(
                    "신규 업무명은 1~200자여야 합니다.");
        }

        validateAssignees(
                change.assigneeIds(),
                eligibleAssignees);

        validateEffort(change.estimatedMd());

        validateDates(
                change.startDate(),
                change.endDate(),
                original.baseDate());

        if (!change.startDate().isAfter(
                original.baseDate())) {

            throw invalid(
                    "신규 업무는 분석 기준일 이후에 시작해야 합니다.");
        }

        TaskInput task =
                new TaskInput(
                        change.taskId(),
                        original.projectId(),
                        change.assigneeIds(),
                        change.startDate(),
                        change.endDate(),
                        change.estimatedMd(),
                        0,
                        false);

        tasks.put(task.id(), task);

        if (change.predecessorIds() != null) {

            replacePredecessors(
                    tasks,
                    dependencies,
                    task.id(),
                    change.predecessorIds());
        }
    }

    /**
     * 업무의 기존 선행 관계를 가상의 조건으로 교체한다.
     */
    private static void replacePredecessors(
            final Map<Long, TaskInput> tasks,
            final List<DependencyInput> dependencies,
            final long taskId,
            final Set<Long> predecessorIds) {

        if (predecessorIds == null) {

            throw invalid(
                    "선행 업무 조건을 지정해야 합니다.");
        }

        for (Long predecessorId : predecessorIds) {

            if (predecessorId == taskId
                    || !tasks.containsKey(predecessorId)) {

                throw invalid(
                        "올바르지 않은 선행 업무 관계입니다.");
            }
        }

        dependencies.removeIf(
                dependency ->
                        dependency.successorId() == taskId);

        predecessorIds.stream()
                .sorted()
                .forEach(predecessorId ->
                        dependencies.add(
                                new DependencyInput(
                                        predecessorId,
                                        taskId)));
    }

    private static TaskInput copyTask(
            final TaskInput original,
            final Set<Long> assignees,
            final LocalDate start,
            final LocalDate end,
            final BigDecimal estimatedMd,
            final int progress) {

        return new TaskInput(
                original.id(),
                original.projectId(),
                assignees,
                start,
                end,
                estimatedMd,
                progress,
                progress == 100);
    }

    /**
     * 위험 점수가 모두 계산된 경우에만 감소량을 산출한다.
     *
     * 양수: 위험 감소
     * 0: 변화 없음
     * 음수: 위험 증가
     */
    private static BigDecimal calculateReduction(
            final RiskResult before,
            final RiskResult after) {

        if (before.scoreBasis() == null
                || after.scoreBasis() == null) {

            return null;
        }

        return before.scoreBasis()
                .total()
                .subtract(
                        after.scoreBasis().total());
    }

    private static void validateAssignees(
            final Set<Long> assignees,
            final Set<Long> eligibleAssignees) {

        if (assignees == null
                || assignees.isEmpty()
                || !eligibleAssignees.containsAll(assignees)) {

            throw invalid(
                    "기준 분석에 포함된 담당자만 지정할 수 있습니다.");
        }
    }

    private static void validateEffort(
            final BigDecimal effort) {

        if (effort == null
                || effort.signum() <= 0
                || effort.compareTo(MAX_EFFORT_MD) > 0
                || effort.stripTrailingZeros().scale() > 2) {

            throw invalid(
                    "예상 공수는 0보다 크고 3650MD 이하이며 소수점 둘째 자리까지 허용합니다.");
        }
    }

    private static void validateDates(
            final LocalDate start,
            final LocalDate end,
            final LocalDate baseDate) {

        validateDate(start, baseDate);
        validateDate(end, baseDate);

        if (start.isAfter(end)) {

            throw invalid(
                    "시작일은 종료일보다 늦을 수 없습니다.");
        }

        if (ChronoUnit.DAYS.between(start, end) > 3660) {

            throw invalid(
                    "가상 업무 일정이 허용 범위를 초과했습니다.");
        }
    }

    private static void validateDate(
            final LocalDate date,
            final LocalDate baseDate) {

        if (date == null
                || date.isBefore(baseDate.minusYears(10))
                || date.isAfter(baseDate.plusYears(10))) {

            throw invalid(
                    "가상 변경 날짜가 허용 범위를 초과했습니다.");
        }
    }

    private static IllegalArgumentException invalid(
            final String message) {

        return new IllegalArgumentException(message);
    }
}