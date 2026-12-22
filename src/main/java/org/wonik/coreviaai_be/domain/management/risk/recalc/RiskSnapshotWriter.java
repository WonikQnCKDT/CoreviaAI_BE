package org.wonik.coreviaai_be.domain.management.risk.recalc;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;

import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;

import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 리스크 분석 결과 저장.
 *
 * 자동 분석은 최신 분석 포인터를 갱신한다.
 * 수동 분석은 분석 이력만 저장하며 최신 자동 분석 결과는 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskSnapshotWriter {

    private final RiskSnapshotRepository snapshotRepository;

    private final RiskTaskResultRepository taskResultRepository;

    private final RiskPersonLoadResultRepository
            personLoadResultRepository;

    private final ProjectRiskLatestRepository latestRepository;

    private final ObjectMapper objectMapper;

    /**
     * 기존 결과 전용 스냅샷 저장 호환 경로. 신규 자동 워커는 saveAutomatic을 사용한다.
     */
    @Transactional
    public long save(
            final RiskResult result,
            final String ruleVersion,
            final Instant calculatedAt) {

        return saveOfficial(result, ruleVersion, calculatedAt,
                RiskAnalysisPeriod.defaultFor(result.baseDate()), null);
    }

    /** 워커가 계산에 사용한 동일 입력을 결과와 원자적으로 저장한다. 재계산하지 않는다. */
    @Transactional
    public long saveAutomatic(
            final RiskInput input,
            final RiskResult result,
            final String ruleVersion,
            final Instant calculatedAt) {

        if (input.projectId() != result.projectId()
                || !input.baseDate().equals(result.baseDate())
                || !input.projectPlannedEnd().equals(result.projectPlannedEnd())) {
            throw new IllegalArgumentException("자동 분석 입력과 결과가 일치하지 않습니다.");
        }
        return saveOfficial(result, ruleVersion, calculatedAt, input.analysisPeriod(),
                objectMapper.writeValueAsString(input));
    }

    private long saveOfficial(final RiskResult result, final String ruleVersion,
            final Instant calculatedAt, final RiskAnalysisPeriod period, final String analysisInput) {
        final long snapshotId = persist(result, ruleVersion, calculatedAt, period, null, analysisInput);

        // 자동 분석에 한해서 최신 분석 포인터를 옮긴다.
        latestRepository
                .findById(result.projectId())
                .ifPresentOrElse(
                        latest -> latest.moveTo(
                                snapshotId,
                                calculatedAt),

                        () -> latestRepository.save(
                                new ProjectRiskLatest(
                                        result.projectId(),
                                        snapshotId,
                                        calculatedAt)));

        return snapshotId;
    }

    /**
     * 수동 분석 실행 및 저장.
     *
     * 입력과 결과가 일치하도록 이 메서드에서 직접 계산한다.
     * 요청자 권한은 호출하는 서비스에서 검증한다.
     *
     * 실제 WBS, 승인 계획 및 자동 분석 포인터는 변경하지 않는다.
     */
    @Transactional
    public long saveManual(
            final RiskInput input,
            final Long requestedBy,
            final String ruleVersion,
            final Instant calculatedAt) {

        if (requestedBy == null || requestedBy <= 0) {
            throw new IllegalArgumentException(
                    "수동 분석 실행자는 필수입니다.");
        }

        final RiskResult result =
                RiskEngine.compute(input);

        final String analysisInput =
                objectMapper.writeValueAsString(input);

        return persist(
                result,
                ruleVersion,
                calculatedAt,
                input.analysisPeriod(),
                requestedBy,
                analysisInput);
    }

    /**
     * 공통 스냅샷 저장.
     */
    private long persist(
            final RiskResult result,
            final String ruleVersion,
            final Instant calculatedAt,
            final RiskAnalysisPeriod period,
            final Long requestedBy,
            final String analysisInput) {

        final var basis = result.scoreBasis();

        final RiskSnapshot snapshot =
                snapshotRepository.save(
                        new RiskSnapshot(
                                result.projectId(),
                                result.baseDate(),
                                calculatedAt,
                                ruleVersion,
                                result.projectPlannedEnd(),
                                result.projectExpectedEnd(),
                                result.projectDelayDays(),
                                result.tasks().size(),

                                basis == null
                                        ? null
                                        : RiskScoreCalculator.storageScore(basis.total()),

                                basis == null
                                        ? null
                                        : objectMapper.writeValueAsString(
                                                basis),

                                period,
                                requestedBy,
                                analysisInput));

        final Long snapshotId = snapshot.getId();

        // 업무별 일정 지연 및 일정 영향도 결과 저장
        taskResultRepository.saveAll(
                result.tasks()
                        .stream()
                        .map(task -> toTaskEntity(
                                snapshotId,
                                task))
                        .toList());

        // 담당자별 과부하 결과 저장
        personLoadResultRepository.saveAll(
                result.persons()
                        .stream()
                        .map(person -> toPersonEntity(
                                snapshotId,
                                person))
                        .toList());

        return snapshotId;
    }

    private static RiskTaskResult toTaskEntity(
            final Long snapshotId,
            final TaskRiskResult task) {

        final var d = task.delay();
        final var i = task.impact();

        return new RiskTaskResult(
                snapshotId,
                task.taskId(),
                task.delayJudgment(),
                task.impactStatus(),

                d.d01(),
                d.d02(),
                d.d03(),
                d.d04(),
                d.d05(),
                d.d06(),
                d.d07(),
                d.d08(),
                d.d09(),
                d.d10(),
                d.zeroCapacity(),
                d.d11(),

                i.i01(),
                i.i02(),
                i.i03(),
                i.i06(),
                i.i07(),
                i.i05Inbound(),
                i.i12(),
                i.i14(),
                task.impactCause());
    }

    private static RiskPersonLoadResult toPersonEntity(
            final Long snapshotId,
            final PersonLoadResult person) {

        return new RiskPersonLoadResult(
                snapshotId,
                person.personId(),
                person.w01(),
                person.w02(),
                person.w03(),
                person.w04(),
                person.judgment());
    }
}
