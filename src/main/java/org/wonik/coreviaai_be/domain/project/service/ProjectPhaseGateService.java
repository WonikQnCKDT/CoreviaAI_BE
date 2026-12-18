package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.PhaseGateHistory;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.GateStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateDecision;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseGateEventType;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.PhaseGateHistoryRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.project.service.result.PhaseGateHistoryResult;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectPhaseResult;
import java.util.UUID;

/**
 * 단계 시작·완료(FR-PRJ-05, PM만)와 선택적 게이트 판정. 단계 전환은 승인 없이 가능하고,
 * 게이트 판정은 단계를 완료한 뒤 게이트 승인 액터만 한다. PM과 단계 완료자는 판정할 수 없다.
 */
@Service
@RequiredArgsConstructor
public class ProjectPhaseGateService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final ProjectPhaseRepository phaseRepository;
	private final PhaseGateHistoryRepository historyRepository;
	private final UserRepository userRepository;
	private final AuditLogger auditLogger;
	private final Clock clock;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String PHASE_START = "PHASE_START";
	private static final String PHASE_COMPLETE = "PHASE_COMPLETE";
	private static final String PHASE_GATE_DECISION = "PHASE_GATE_DECISION";

	/** 같은 requestId 재전송에는 최초 시작 결과를 돌려준다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public ProjectPhaseResult startIdempotent(final AuditActor actor, final UUID requestId, final Long projectId,
		final Long phaseId) {
		final String hash = RequestFingerprint.of(projectId, phaseId);
		return idempotentRequests.execute(actor.userId(), PHASE_START, requestId, hash, ProjectPhaseResult.class,
			() -> requireSettingsManager(actor, projectId), () -> ProjectPhaseResult.from(start(actor, projectId, phaseId)));
	}

	/** 같은 requestId 재전송에는 최초 완료 결과를 돌려준다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public ProjectPhaseResult completeIdempotent(final AuditActor actor, final UUID requestId, final Long projectId,
		final Long phaseId) {
		final String hash = RequestFingerprint.of(projectId, phaseId);
		return idempotentRequests.execute(actor.userId(), PHASE_COMPLETE, requestId, hash, ProjectPhaseResult.class,
			() -> requireSettingsManager(actor, projectId), () -> ProjectPhaseResult.from(complete(actor, projectId, phaseId)));
	}

	/** 같은 requestId 재전송에는 최초 게이트 판정 결과를 돌려준다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public ProjectPhaseResult decideGateIdempotent(final AuditActor actor, final UUID requestId, final Long projectId,
		final Long phaseId, final PhaseGateDecision decision, final String comment) {
		final String hash = RequestFingerprint.of(projectId, phaseId, decision, comment);
		return idempotentRequests.execute(actor.userId(), PHASE_GATE_DECISION, requestId, hash,
			ProjectPhaseResult.class,
			() -> requireGateReviewer(actor, projectId), () -> ProjectPhaseResult.from(decideGate(actor, projectId, phaseId, decision, comment)));
	}

	/** 단계 시작·완료 권한: 관리 가능한 프로젝트의 PM이며 설정 변경 행위 권한이 있어야 한다. */
	private void requireSettingsManager(final AuditActor actor, final Long projectId) {
		accessPolicy.getManagedProjectForUpdate(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.PROJECT_SETTINGS);
	}

	/** 게이트 판정 권한: 보이는 프로젝트에서 PM이 아닌 산출물 검토 권한자여야 한다. */
	private void requireGateReviewer(final AuditActor actor, final Long projectId) {
		accessPolicy.getVisibleProject(actor.userId(), projectId);
		if (accessPolicy.isPm(actor.userId(), projectId)) {
			throw new CustomException(ErrorCode.GATE_DECISION_NOT_ALLOWED);
		}
		projectActionGate.require(actor.userId(), projectId, ProjectAction.DELIVERABLE_REVIEW);
	}

	@Transactional
	public ProjectPhase start(final AuditActor actor, final Long projectId, final Long phaseId) {
		requireSettingsManager(actor, projectId);
		final ProjectPhase phase = getPhase(projectId, phaseId);
		if (phase.getStatus() != PhaseStatus.NOT_STARTED) {
			throw new CustomException(ErrorCode.PHASE_STATUS_INVALID);
		}
		phase.start(LocalDate.now(clock));
		historyRepository.save(PhaseGateHistory.of(phaseId, PhaseGateEventType.PHASE_STARTED, null, null,
			actor.userId(), clock.instant()));
		auditLogger.record(actor, AuditAction.PROJECT_PHASE_STARTED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("phaseId", phaseId).value("name", phase.getName()));
		return phase;
	}

	@Transactional
	public ProjectPhase complete(final AuditActor actor, final Long projectId, final Long phaseId) {
		requireSettingsManager(actor, projectId);
		final ProjectPhase phase = getPhase(projectId, phaseId);
		if (phase.getStatus() != PhaseStatus.IN_PROGRESS) {
			throw new CustomException(ErrorCode.PHASE_STATUS_INVALID);
		}
		phase.complete(LocalDate.now(clock));
		historyRepository.save(PhaseGateHistory.of(phaseId, PhaseGateEventType.PHASE_COMPLETED, null, null,
			actor.userId(), clock.instant()));
		auditLogger.record(actor, AuditAction.PROJECT_PHASE_COMPLETED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("phaseId", phaseId).value("name", phase.getName()));
		return phase;
	}

	@Transactional
	public ProjectPhase decideGate(
		final AuditActor actor,
		final Long projectId,
		final Long phaseId,
		final PhaseGateDecision decision,
		final String comment
	) {
		requireGateReviewer(actor, projectId);
		final ProjectPhase phase = getPhase(projectId, phaseId);
		if (phase.getGateApproverActor() == null) {
			throw new CustomException(ErrorCode.PHASE_GATE_NOT_CONFIGURED);
		}
		if (phase.getStatus() != PhaseStatus.COMPLETED) {
			throw new CustomException(ErrorCode.PHASE_NOT_COMPLETED);
		}
		if (phase.getGateStatus() != GateStatus.PENDING) {
			throw new CustomException(ErrorCode.GATE_ALREADY_DECIDED);
		}
		if (!projectActionGate.actorsOf(actor.userId(), projectId).contains(phase.getGateApproverActor())) {
			throw new CustomException(ErrorCode.GATE_DECISION_NOT_ALLOWED);
		}
		final Long completedBy = historyRepository
			.findFirstByPhaseIdAndEventTypeOrderByIdDesc(phaseId, PhaseGateEventType.PHASE_COMPLETED)
			.map(PhaseGateHistory::getDecidedBy)
			.orElse(null);
		if (actor.userId().equals(completedBy)) {
			throw new CustomException(ErrorCode.SELF_APPROVAL_NOT_ALLOWED);
		}
		final String normalized = comment == null || comment.isBlank() ? null : comment.strip();
		if (decision == PhaseGateDecision.REJECT && normalized == null) {
			throw new CustomException(ErrorCode.GATE_COMMENT_REQUIRED);
		}
		final boolean passed = decision == PhaseGateDecision.PASS;
		phase.decideGate(passed ? GateStatus.PASSED : GateStatus.REJECTED);
		historyRepository.save(PhaseGateHistory.of(phaseId,
			passed ? PhaseGateEventType.GATE_PASSED : PhaseGateEventType.GATE_REJECTED,
			phase.getGateApproverActor(), normalized, actor.userId(), clock.instant()));
		auditLogger.record(actor, AuditAction.PROJECT_PHASE_GATE_DECIDED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("phaseId", phaseId).value("decision", decision.name()));
		return phase;
	}

	/** 단계 이력 조회(FR-PRJ-05 인수: 선택적 승인 결과·의견·이력 보관). 프로젝트를 볼 수 있으면 조회한다. */
	@Transactional(readOnly = true)
	public CursorPage<PhaseGateHistoryResult> findHistories(
		final Long viewerId,
		final Long projectId,
		final Long phaseId,
		final CursorPageRequest page
	) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		getPhase(projectId, phaseId);
		final CursorPage<PhaseGateHistory> histories = CursorPage.of(
			historyRepository.findPageByPhaseId(phaseId, page.cursorId(), page.fetchPageable()),
			page.size(),
			PhaseGateHistory::getId
		);
		final Set<Long> userIds = histories.items().stream().map(PhaseGateHistory::getDecidedBy)
			.collect(Collectors.toSet());
		final Map<Long, String> names = userRepository.findAllById(userIds).stream()
			.collect(Collectors.toMap(User::getId, User::getName));
		return histories.map(history -> new PhaseGateHistoryResult(history, names.get(history.getDecidedBy())));
	}

	private ProjectPhase getPhase(final Long projectId, final Long phaseId) {
		return phaseRepository.findByIdAndProjectId(phaseId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_PHASE_NOT_FOUND));
	}
}
