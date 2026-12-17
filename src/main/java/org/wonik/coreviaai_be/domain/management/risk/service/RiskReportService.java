package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData;

import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskWbsTaskRepository;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 프로젝트 리스크 분석 보고서 데이터 조회.
 *
 * 저장된 분석 스냅샷을 기준으로 보고서 데이터를 구성한다.
 * 실제 프로젝트 업무와 공식 위험 점수는 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskReportService {

    /**
     * 선택한 분석을 포함한 최대 추이 항목 수.
     */
    private static final int HISTORY_LIMIT = 12;

    /**
     * 보고서에 포함할 최대 저장 시나리오 수.
     */
    private static final int SCENARIO_LIMIT = 5;

    private final ProjectAccessPolicy accessPolicy;

    private final RiskSnapshotRepository snapshots;
    private final RiskPersonLoadResultRepository personResults;
    private final RiskWbsTaskRepository wbsTasks;
    private final UserRepository users;

    private final RiskScoreQueryService scoreQueryService;
    private final RiskSimulationService simulationService;
    private final RiskMitigationRecommendationService recommendationService;
    private final RiskScenarioService scenarioService;

    private final ObjectMapper objectMapper;

    /**
     * 보고서 생성에 필요한 분석 데이터를 조회한다.
     *
     * snapshotId가 null이면 최신 공식 분석을 사용한다.
     *
     * 조회 권한은 프로젝트 공개 범위와
     * 기존 리스크 상세 조회 정책을 따른다.
     */
    @Transactional(readOnly = true)
    public RiskReportData find(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        // 기존 공개 범위 및 상세 분석 권한 검증
        simulationService.requireAccess(
                viewerId,
                projectId);

        final var project =
                accessPolicy.getVisibleProject(
                        viewerId,
                        projectId);

        final RiskSnapshot snapshot =
                requireSnapshot(
                        projectId,
                        snapshotId);

        // 반드시 동일한 스냅샷의 점수 및 상세 결과 조회
        final var score =
                scoreQueryService.find(
                        viewerId,
                        projectId,
                        snapshot.getId(),
                        true);

        // 수동 분석의 원본 입력 복원
        final RiskInput original =
                readOriginalInput(snapshot);

        final List<RiskReportData.HistoryRow> history =
                readHistory(snapshot);

        // 저장된 담당자별 과부하 분석 결과
        final List<PersonLoadResult> loads =
                personResults
                        .findAllBySnapshotIdOrderByPersonIdAsc(
                                snapshot.getId())
                        .stream()
                        .map(row -> new PersonLoadResult(
                                row.getPersonId(),
                                row.getW01(),
                                row.getW02(),
                                row.getW03(),
                                row.getW04(),
                                row.getJudgment()))
                        .toList();

        final List<RiskTaskDetailResponse> taskResults =
                score.tasks() == null
                        ? List.of()
                        : score.tasks();

        // 분석 결과에 존재하는 현재 프로젝트 업무만 조회
        final Map<Long, WbsTask> currentTasks =
                readCurrentTasks(
                        projectId,
                        taskResults);

        // 수동 분석 당시 업무 정보
        final Map<Long, TaskInput> originalTasks =
                original == null
                        ? Map.of()
                        : original.projectTasks()
                                .stream()
                                .filter(task ->
                                        task.projectId() == projectId)
                                .collect(Collectors.toMap(
                                        TaskInput::id,
                                        Function.identity()));

        // 보고서에 필요한 사용자 이름 일괄 조회
        final Map<Long, String> personNames =
                readPersonNames(
                        loads,
                        originalTasks,
                        currentTasks,
                        snapshot.isManualAnalysis());

        final List<RiskReportData.TaskRow> taskRows =
                taskResults.stream()
                        .map(task -> toTaskRow(
                                task,
                                currentTasks,
                                originalTasks,
                                personNames,
                                snapshot.isManualAnalysis()))
                        .toList();

        final List<RiskReportData.PersonRow> personRows =
                loads.stream()
                        .map(load ->
                                new RiskReportData.PersonRow(
                                        load,
                                        personLabel(
                                                load.personId(),
                                                personNames)))
                        .toList();

        // 대응 방안은 기존 시뮬레이션 계산 결과를 활용
        // LLM을 다시 호출하지 않는다.
        RiskMitigationRecommendationService.RecommendationView
                recommendations = null;

        if (snapshot.isManualAnalysis()
                && original != null
                && score.riskScore() != null
                && RiskRecalcWorker.RULE_VERSION.equals(
                        snapshot.getRuleVersion())) {

            recommendations =
                    recommendationService.recommend(
                            viewerId,
                            projectId,
                            snapshot.getId());
        }

        // 선택한 분석을 기준으로 저장된 시나리오만 조회
        List<RiskScenarioService.ScenarioView> scenarios =
                List.of();

        long totalScenarioCount = 0;

        if (snapshot.isManualAnalysis()) {

            final var page =
                    scenarioService.findPage(
                            viewerId,
                            projectId,
                            snapshot.getId(),
                            0,
                            SCENARIO_LIMIT);

            totalScenarioCount =
                    page.totalElements();

            scenarios =
                    page.items()
                            .stream()
                            .map(item ->
                                    scenarioService.find(
                                            viewerId,
                                            projectId,
                                            snapshot.getId(),
                                            item.scenarioId()))
                            .toList();
        }

        return new RiskReportData(
                projectId,
                project.getName(),
                score,

                snapshot.getAnalysisStartDate(),
                snapshot.getAnalysisEndDate(),

                snapshot.getProjectPlannedEnd(),
                snapshot.getProjectExpectedEnd(),
                snapshot.getProjectDelayDays(),

                snapshot.isManualAnalysis(),

                history,
                taskRows,
                personRows,

                recommendations,
                scenarios,
                totalScenarioCount);
    }

    /**
     * 최신 또는 지정 분석 스냅샷 조회.
     */
    private RiskSnapshot requireSnapshot(
            final Long projectId,
            final Long snapshotId) {

        final var result =
                snapshotId == null

                        ? snapshots.findLatestForProject(
                                projectId)

                        : snapshots.findByProjectIdAndId(
                                projectId,
                                snapshotId);

        return result.orElseThrow(() ->
                new CustomException(
                        ErrorCode.RISK_SNAPSHOT_NOT_FOUND));
    }

    /**
     * 저장된 수동 분석 입력을 복원한다.
     *
     * 현재 WBS 데이터를 사용해 과거 입력을
     * 새롭게 구성하지 않는다.
     */
    private RiskInput readOriginalInput(
            final RiskSnapshot snapshot) {

        if (!snapshot.isManualAnalysis()
                || snapshot.getAnalysisInput() == null) {

            return null;
        }

        final RiskInput input =
                objectMapper.readValue(
                        snapshot.getAnalysisInput(),
                        RiskInput.class);

        if (input == null
                || input.projectId() != snapshot.getProjectId()
                || !Objects.equals(
                        input.baseDate(),
                        snapshot.getBaseDate())
                || !Objects.equals(
                        input.analysisPeriod().startDate(),
                        snapshot.getAnalysisStartDate())
                || !Objects.equals(
                        input.analysisPeriod().endDate(),
                        snapshot.getAnalysisEndDate())) {

            throw new IllegalStateException(
                    "저장된 분석 입력과 스냅샷이 일치하지 않습니다.");
        }

        return input;
    }

    /**
     * 선택한 분석 시점까지의 위험 점수 추이.
     */
    private List<RiskReportData.HistoryRow> readHistory(
            final RiskSnapshot selected) {

        final List<RiskSnapshot> rows =
                new ArrayList<>(
                        snapshots.findReportHistoryBefore(
                                selected.getProjectId(),
                                selected.isManualAnalysis(),
                                selected.getCalculatedAt(),
                                selected.getId(),
                                PageRequest.of(
                                        0,
                                        HISTORY_LIMIT - 1)));

        // 선택한 분석 결과 포함
        rows.add(0, selected);

        // 그래프 표시를 위한 시간순 정렬
        Collections.reverse(rows);

        return rows.stream()
                .map(this::toHistoryRow)
                .toList();
    }

    /**
     * 기존 점수 표시 규칙을 동일하게 적용한다.
     */
    private RiskReportData.HistoryRow toHistoryRow(
            final RiskSnapshot snapshot) {

        RiskScoreBasis basis = null;
        Integer score = null;

        if (snapshot.getRiskScore() != null) {

            basis =
                    objectMapper.readValue(
                            snapshot.getScoreBasis(),
                            RiskScoreBasis.class);

            if (basis == null) {

                throw new IllegalStateException(
                        "Missing score basis for snapshot "
                                + snapshot.getId());
            }

            score =
                    snapshot.getRiskScore()
                            .setScale(
                                    0,
                                    RoundingMode.HALF_UP)
                            .intValueExact();
        }

        final var item =
                new RiskScoreHistoryResponse.Item(
                        snapshot.getId(),
                        snapshot.getBaseDate(),
                        snapshot.getCalculatedAt(),
                        score,

                        basis == null
                                ? null
                                : basis.planVersion(),

                        basis == null
                                ? null
                                : basis.scoreVersion(),

                        snapshot.getRuleVersion());

        return new RiskReportData.HistoryRow(
                item,
                snapshot.getAnalysisStartDate(),
                snapshot.getAnalysisEndDate());
    }

    /**
     * 분석 결과에 포함된 동일 프로젝트 업무만 조회.
     */
    private Map<Long, WbsTask> readCurrentTasks(
            final Long projectId,
            final List<RiskTaskDetailResponse> results) {

        final List<Long> taskIds =
                results.stream()
                        .map(RiskTaskDetailResponse::taskId)
                        .distinct()
                        .toList();

        if (taskIds.isEmpty()) {
            return Map.of();
        }

        return wbsTasks.findAllById(taskIds)
                .stream()
                .filter(task ->
                        Objects.equals(
                                task.getProjectId(),
                                projectId))
                .collect(Collectors.toMap(
                        WbsTask::getId,
                        Function.identity()));
    }

    /**
     * 필요한 사용자 이름만 일괄 조회.
     */
    private Map<Long, String> readPersonNames(
            final List<PersonLoadResult> loads,
            final Map<Long, TaskInput> originalTasks,
            final Map<Long, WbsTask> currentTasks,
            final boolean manualAnalysis) {

        final Set<Long> personIds =
                new HashSet<>();

        loads.forEach(load ->
                personIds.add(load.personId()));

        if (manualAnalysis) {

            originalTasks.values()
                    .forEach(task ->
                            personIds.addAll(
                                    task.assigneeIds()));

        } else {

            currentTasks.values()
                    .forEach(task ->
                            personIds.addAll(
                                    task.getAssigneeUserIds()));
        }

        final Map<Long, String> names =
                new HashMap<>();

        if (personIds.isEmpty()) {
            return names;
        }

        for (User user : users.findAllById(personIds)) {

            names.put(
                    user.getId(),
                    user.getName());
        }

        return names;
    }

    /**
     * 업무별 분석 결과와 보고서 표시 정보를 구성한다.
     */
    private RiskReportData.TaskRow toTaskRow(
            final RiskTaskDetailResponse result,
            final Map<Long, WbsTask> currentTasks,
            final Map<Long, TaskInput> originalTasks,
            final Map<Long, String> personNames,
            final boolean manualAnalysis) {

        final WbsTask current =
                currentTasks.get(result.taskId());

        final TaskInput original =
                originalTasks.get(result.taskId());

        final String taskName =
                current == null
                        ? "업무 #" + result.taskId()
                        : current.getName();

        final Set<Long> assigneeIds;

        final java.time.LocalDate plannedEnd;

        if (manualAnalysis) {

            // 수동 분석은 실제 분석 당시 데이터 사용
            assigneeIds =
                    original == null
                            ? Set.of()
                            : original.assigneeIds();

            plannedEnd =
                    original == null
                            ? null
                            : original.endDate();

        } else {

            // 자동 분석의 업무 표시 정보는 현재 WBS 참조
            assigneeIds =
                    current == null
                            ? Set.of()
                            : current.getAssigneeUserIds();

            plannedEnd =
                    current == null
                            ? null
                            : current.getEndDate();
        }

        final List<String> assigneeNames =
                assigneeIds.stream()
                        .sorted()
                        .map(id ->
                                personLabel(
                                        id,
                                        personNames))
                        .toList();

        return new RiskReportData.TaskRow(
                result,
                taskName,
                assigneeNames,
                plannedEnd);
    }

    /**
     * 사용자 이름을 조회할 수 없는 경우 ID로 표시한다.
     */
    private String personLabel(
            final Long personId,
            final Map<Long, String> names) {

        final String name =
                names.get(personId);

        return name == null || name.isBlank()

                ? "사용자 #" + personId

                : name;
    }
}