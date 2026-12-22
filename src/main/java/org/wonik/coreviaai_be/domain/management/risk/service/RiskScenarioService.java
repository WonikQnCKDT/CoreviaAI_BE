package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskScenario;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskScenarioRepository;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.SimulationView;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 리스크 개선 시나리오 저장 및 조회.
 *
 * 조회는 프로젝트 공개 범위에 따라 허용한다.
 * 저장 및 관리 권한은 PM으로 제한한다.
 *
 * 실제 프로젝트 업무와 기준 분석은 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskScenarioService {

    private static final String REQUEST_SCOPE =
            "RISK_SCENARIO_CREATE";

    private final RiskScenarioRepository scenarios;
    private final RiskSimulationService simulationService;

    private final IdempotentRequestExecutor idempotentRequests;

    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * 시나리오 상세 응답.
     */
    public record ScenarioView(

            Long scenarioId,
            Long projectId,
            Long baseSnapshotId,

            String name,

            Long createdBy,
            Instant createdAt,

            SimulationView simulation) {
    }

    /**
     * 시나리오 목록 요약 응답.
     */
    public record ScenarioSummary(

            Long scenarioId,
            Long projectId,
            Long baseSnapshotId,

            String name,

            Long createdBy,
            Instant createdAt,

            Integer beforeRiskScore,
            Integer afterRiskScore,

            BigDecimal riskReduction,
            Integer displayRiskReduction,

            LocalDate afterExpectedEnd,
            int afterDelayDays) {
    }

    /**
     * 페이지 단위 시나리오 목록.
     */
    public record ScenarioPage(

            List<ScenarioSummary> items,

            int page,
            int size,

            long totalElements,
            int totalPages) {
    }

    /**
     * 리스크 개선 시나리오 저장.
     *
     * PM에게만 저장을 허용한다.
     * 동일한 requestId의 중복 요청은
     * 기존 시나리오를 반환한다.
     */
    @Transactional
    public ScenarioView save(

            final Long viewerId,
            final Long projectId,
            final Long snapshotId,

            final UUID requestId,

            final String name,

            final List<Change> changes) {

        // 조회 권한과 저장 권한을 분리한다.
        requireManageScope(
                viewerId,
                projectId,
                snapshotId);

        if (requestId == null

                || name == null

                || name.isBlank()

                || name.strip().length()
                        > RiskScenario.MAX_NAME_LENGTH

                || changes == null

                || changes.isEmpty()

                || changes.size() > 30

                || changes.stream()
                        .anyMatch(change -> change == null)) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_SIMULATION);
        }

        final String normalizedName =
                name.strip();

        final String hash =
                fingerprint(
                        projectId,
                        snapshotId,
                        normalizedName,
                        changes);

        /*
         * 공통 멱등 처리 기능 재사용.
         *
         * 동일한 요청이 다시 전달되더라도
         * PM 권한 및 기준 스냅샷을 재검증한다.
         */
        final Long scenarioId =
                idempotentRequests.execute(

                        viewerId,

                        REQUEST_SCOPE,

                        requestId,

                        hash,

                        Long.class,

                        () -> requireManageScope(
                                viewerId,
                                projectId,
                                snapshotId),

                        () -> createScenario(
                                viewerId,
                                projectId,
                                snapshotId,
                                normalizedName,
                                changes));

        return findScenario(
                projectId,
                snapshotId,
                scenarioId);
    }

    /**
     * 실제 시뮬레이션을 실행한 결과만 저장한다.
     */
    private Long createScenario(

            final Long viewerId,

            final Long projectId,
            final Long snapshotId,

            final String name,

            final List<Change> changes) {

        final SimulationView simulation =
                simulationService.simulate(
                        viewerId,
                        projectId,
                        snapshotId,
                        changes);

        final String changesJson =
                objectMapper.writeValueAsString(
                        simulation.changes());

        final String resultJson =
                objectMapper.writeValueAsString(
                        simulation);

        final RiskScenario scenario =
                new RiskScenario(

                        projectId,

                        snapshotId,

                        name,

                        changesJson,

                        resultJson,

                        viewerId,

                        clock.instant()
                                .truncatedTo(
                                        ChronoUnit.MICROS));

        return scenarios.saveAndFlush(scenario)
                .getId();
    }

    /**
     * 동일한 기준 분석에 속한 시나리오 목록 조회.
     *
     * 프로젝트 공개 범위 내 사용자에게 허용한다.
     */
    @Transactional(readOnly = true)
    public ScenarioPage findPage(

            final Long viewerId,

            final Long projectId,
            final Long snapshotId,

            final int page,
            final int size) {

        requireScope(
                viewerId,
                projectId,
                snapshotId);

        if (page < 0 || size < 1 || size > 50) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_SIMULATION);
        }

        final var result =
                scenarios

                        .findByProjectIdAndBaseSnapshotIdOrderByIdDesc(

                                projectId,

                                snapshotId,

                                PageRequest.of(
                                        page,
                                        size));

        return new ScenarioPage(

                result.getContent()

                        .stream()

                        .map(this::toSummary)

                        .toList(),

                result.getNumber(),

                result.getSize(),

                result.getTotalElements(),

                result.getTotalPages());
    }

    /**
     * 저장된 시나리오 상세 조회.
     *
     * 현재 WBS를 이용해 다시 계산하지 않는다.
     */
    @Transactional(readOnly = true)
    public ScenarioView find(

            final Long viewerId,

            final Long projectId,
            final Long snapshotId,

            final Long scenarioId) {

        requireScope(
                viewerId,
                projectId,
                snapshotId);

        return findScenario(
                projectId,
                snapshotId,
                scenarioId);
    }

    /**
     * 동일 프로젝트 및 기준 스냅샷 범위에서만 조회한다.
     */
    private ScenarioView findScenario(

            final Long projectId,

            final Long snapshotId,

            final Long scenarioId) {

        final RiskScenario scenario =
                scenarios

                        .findByProjectIdAndBaseSnapshotIdAndId(

                                projectId,

                                snapshotId,

                                scenarioId)

                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.RISK_SCENARIO_NOT_FOUND));

        return toView(scenario);
    }

    /**
     * 프로젝트 공개 범위 및 재현 가능한 분석 스냅샷을 검증한다.
     *
     * 시나리오 목록, 상세 및 비교 조회에 사용한다.
     */
    private void requireScope(

            final Long viewerId,

            final Long projectId,

            final Long snapshotId) {

        simulationService.requireAccess(
                viewerId,
                projectId);

        simulationService.requireSnapshot(
                projectId,
                snapshotId);
    }

    /**
     * 시나리오 관리 권한 검증.
     *
     * 저장 및 멱등 재요청은 PM에게만 허용한다.
     */
    private void requireManageScope(

            final Long viewerId,

            final Long projectId,

            final Long snapshotId) {

        simulationService.requireManageAccess(
                viewerId,
                projectId);

        simulationService.requireSnapshot(
                projectId,
                snapshotId);
    }

    /**
     * 저장된 JSONB 결과를 복원한다.
     */
    private SimulationView readSimulation(
            final RiskScenario scenario) {

        return objectMapper.readValue(

                scenario.getResult(),

                SimulationView.class).withConsistentDisplayScores();
    }

    /**
     * 상세 응답 구성.
     */
    private ScenarioView toView(
            final RiskScenario scenario) {

        return new ScenarioView(

                scenario.getId(),

                scenario.getProjectId(),

                scenario.getBaseSnapshotId(),

                scenario.getName(),

                scenario.getCreatedBy(),

                scenario.getCreatedAt(),

                readSimulation(scenario));
    }

    /**
     * 목록에서는 전체 업무별 분석 결과를
     * 반환하지 않고 요약 결과만 반환한다.
     */
    private ScenarioSummary toSummary(
            final RiskScenario scenario) {

        final SimulationView simulation =
                readSimulation(scenario);

        return new ScenarioSummary(

                scenario.getId(),

                scenario.getProjectId(),

                scenario.getBaseSnapshotId(),

                scenario.getName(),

                scenario.getCreatedBy(),

                scenario.getCreatedAt(),

                simulation.before().riskScore(),

                simulation.after().riskScore(),

                simulation.riskReduction(),

                simulation.displayRiskReduction(),

                simulation.after().projectExpectedEnd(),

                simulation.after().projectDelayDays());
    }

    /**
     * 요청 지문 생성.
     *
     * 변경 조건 목록의 순서는 유지하고,
     * 담당자 및 선행 업무 ID 집합은 정렬한다.
     */
    private String fingerprint(

            final Long projectId,

            final Long snapshotId,

            final String name,

            final List<Change> changes) {

        final List<Object> fields =
                new ArrayList<>();

        fields.add(projectId);
        fields.add(snapshotId);
        fields.add(name);
        fields.add(changes.size());

        for (Change change : changes) {

            fields.add(change.type());

            fields.add(change.taskId());

            addSorted(
                    fields,
                    change.assigneeIds());

            fields.add(

                    change.estimatedMd() == null

                            ? null

                            : change.estimatedMd()
                                    .stripTrailingZeros()
                                    .toPlainString());

            fields.add(change.startDate());

            fields.add(change.endDate());

            fields.add(change.progressPercent());

            addSorted(
                    fields,
                    change.predecessorIds());

            fields.add(change.taskName());
        }

        return RequestFingerprint.of(
                fields.toArray());
    }

    private void addSorted(
            final List<Object> fields,
            final Collection<Long> ids) {

        if (ids == null) {

            fields.add(null);
            return;
        }

        fields.add(ids.size());

        ids.stream()
                .sorted()
                .forEach(fields::add);
    }
}
