package org.wonik.coreviaai_be.domain.feature.deliverable.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.Deliverable;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableVersion;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalAction;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableDecision;
import org.wonik.coreviaai_be.domain.feature.deliverable.policy.DeliverableApprovalPolicy;
import org.wonik.coreviaai_be.domain.feature.deliverable.repository.DeliverableApprovalHistoryRepository;
import org.wonik.coreviaai_be.domain.feature.deliverable.repository.DeliverableApprovalRequestRepository;
import org.wonik.coreviaai_be.domain.feature.deliverable.repository.DeliverableRepository;
import org.wonik.coreviaai_be.domain.feature.deliverable.repository.DeliverableVersionRepository;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.result.DeliverableApprovalView;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.result.DeliverableDetail;
import org.wonik.coreviaai_be.domain.feature.deliverable.service.result.DeliverableSummary;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.service.NotificationService;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFileRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberActorRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorCodec;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;

import lombok.RequiredArgsConstructor;

/**
 * 산출물 등록·버전 유지와 선택적 승인(FR-DOC-05). 승인 대기 여부는 단계 전환을 막지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DeliverableService {

	static final String APPROVAL_MESSAGE_KEY = "notification.approvalRequested";
	private static final int TITLE_MAX = 200;
	private static final int DESCRIPTION_MAX = 4000;
	private static final int COMMENT_MAX = 2000;
	private static final String DELIVERABLE_VERSION_CREATE = "DELIVERABLE_VERSION_CREATE";

	private final DeliverableRepository deliverableRepository;
	private final DeliverableVersionRepository versionRepository;
	private final DeliverableApprovalRequestRepository requestRepository;
	private final DeliverableApprovalHistoryRepository historyRepository;
	private final ProjectPhaseRepository phaseRepository;
	private final ProjectFileRepository fileRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectMemberActorRepository memberActorRepository;
	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final NotificationService notificationService;
	private final AuditLogger auditLogger;
	private final Clock clock;
	private final IdempotentRequestExecutor idempotentRequests;

	@Transactional
	public DeliverableDetail create(
		final AuditActor actor,
		final Long projectId,
		final String title,
		final String description,
		final Long phaseId,
		final Long fileId,
		final boolean requestApproval
	) {
		requireFeature(actor.userId(), projectId, true);
		final String normalizedTitle = required(title, TITLE_MAX);
		final String normalizedDescription = optional(description, DESCRIPTION_MAX);
		requirePhase(projectId, phaseId);
		requireFile(projectId, fileId);
		final ProjectActor approver = requestApproval ? requireGateApprover(projectId) : null;
		final Deliverable saved = deliverableRepository.save(
			Deliverable.of(projectId, phaseId, normalizedTitle, normalizedDescription, actor.userId()));
		final DeliverableVersion version = saveVersion(saved.getId(), 1, null, fileId, actor.userId());
		auditLogger.record(actor, AuditAction.DELIVERABLE_REGISTERED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("deliverableId", saved.getId()).value("title", normalizedTitle));
		if (requestApproval) {
			openRequest(actor, saved, version, approver);
		}
		return detailOf(saved);
	}

	/**
	 * 같은 requestId 재전송에는 최초 추가 결과를 돌려주고 버전·승인 요청을 다시 만들지 않는다.
	 * 같은 requestId에 다른 산출물·내용이면 409.
	 */
	@Transactional
	public DeliverableDetail addVersion(
		final AuditActor actor,
		final Long projectId,
		final UUID requestId,
		final Long deliverableId,
		final String comment,
		final Long fileId,
		final boolean requestApproval
	) {
		final String hash = RequestFingerprint.of(projectId, deliverableId, optional(comment, COMMENT_MAX), fileId,
			requestApproval);
		return idempotentRequests.execute(actor.userId(), DELIVERABLE_VERSION_CREATE, requestId, hash,
			DeliverableDetail.class,
			() -> requireFeature(actor.userId(), projectId, true), () -> addVersionOnce(actor, projectId, deliverableId, comment, fileId, requestApproval));
	}

	private DeliverableDetail addVersionOnce(
		final AuditActor actor,
		final Long projectId,
		final Long deliverableId,
		final String comment,
		final Long fileId,
		final boolean requestApproval
	) {
		requireFeature(actor.userId(), projectId, true);
		final Deliverable deliverable = locked(projectId, deliverableId);
		final String normalizedComment = optional(comment, COMMENT_MAX);
		requireFile(projectId, fileId);
		final ProjectActor approver = requestApproval ? requireGateApprover(projectId) : null;
		if (requestApproval) {
			requireNoPending(deliverable.getId());
		}
		final int nextNo = versionRepository.findFirstByDeliverableIdOrderByVersionNoDesc(deliverable.getId())
			.map(version -> version.getVersionNo() + 1)
			.orElse(1);
		final DeliverableVersion version = saveVersion(deliverable.getId(), nextNo, normalizedComment, fileId, actor.userId());
		auditLogger.record(actor, AuditAction.DELIVERABLE_VERSION_ADDED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("deliverableId", deliverable.getId()).value("versionNo", nextNo));
		if (requestApproval) {
			openRequest(actor, deliverable, version, approver);
		}
		return detailOf(deliverable);
	}

	@Transactional
	public DeliverableApprovalView requestApproval(final AuditActor actor, final Long projectId, final Long deliverableId) {
		requireFeature(actor.userId(), projectId, true);
		final Deliverable deliverable = locked(projectId, deliverableId);
		final ProjectActor approver = requireGateApprover(projectId);
		requireNoPending(deliverable.getId());
		final DeliverableVersion latest = versionRepository.findFirstByDeliverableIdOrderByVersionNoDesc(deliverable.getId())
			.orElseThrow(() -> new CustomException(ErrorCode.INVALID_DELIVERABLE));
		final DeliverableApprovalRequest request = openRequest(actor, deliverable, latest, approver);
		return viewOf(request);
	}

	@Transactional
	public DeliverableApprovalView decide(
		final AuditActor actor,
		final Long projectId,
		final Long requestId,
		final DeliverableDecision decision,
		final String comment
	) {
		requireFeature(actor.userId(), projectId, true);
		final DeliverableApprovalRequest request = lockedRequest(projectId, requestId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.DELIVERABLE_REVIEW);
		if (!projectActionGate.actorsOf(actor.userId(), projectId).contains(request.getApproverActor())) {
			throw new CustomException(ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
		}
		DeliverableApprovalPolicy.requireNotRequester(actor.userId(), request.getRequesterUserId());
		final Instant now = clock.instant();
		final DeliverableApprovalAction action;
		if (decision == DeliverableDecision.APPROVE) {
			request.approve(now);
			action = DeliverableApprovalAction.APPROVE;
		} else if (decision == DeliverableDecision.REJECT) {
			request.reject(now);
			action = DeliverableApprovalAction.REJECT;
		} else {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
		historyRepository.save(DeliverableApprovalHistory.of(
			request.getId(), action, optional(comment, COMMENT_MAX), actor.userId(), now));
		auditLogger.record(actor, AuditAction.DELIVERABLE_APPROVAL_DECIDED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create()
				.value("deliverableId", request.getDeliverableId())
				.value("requestId", request.getId())
				.value("decision", action.name()));
		return viewOf(request);
	}

	@Transactional
	public DeliverableApprovalView cancel(final AuditActor actor, final Long projectId, final Long requestId) {
		requireFeature(actor.userId(), projectId, true);
		final DeliverableApprovalRequest request = lockedRequest(projectId, requestId);
		final boolean requester = actor.userId().equals(request.getRequesterUserId());
		if (!requester && !accessPolicy.isPm(actor.userId(), projectId)) {
			throw new CustomException(ErrorCode.DELIVERABLE_APPROVAL_FORBIDDEN);
		}
		final Instant now = clock.instant();
		request.cancel(now);
		historyRepository.save(DeliverableApprovalHistory.of(
			request.getId(), DeliverableApprovalAction.CANCEL, null, actor.userId(), now));
		auditLogger.record(actor, AuditAction.DELIVERABLE_APPROVAL_CANCELLED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create()
				.value("deliverableId", request.getDeliverableId())
				.value("requestId", request.getId()));
		return viewOf(request);
	}

	@Transactional(readOnly = true)
	public CursorPage<DeliverableSummary> list(final Long viewerId, final Long projectId, final CursorPageRequest page) {
		requireFeature(viewerId, projectId, false);
		final List<Deliverable> fetched = deliverableRepository.findPage(projectId, page.cursorId(), page.fetchPageable());
		final boolean hasNext = fetched.size() > page.size();
		final List<Deliverable> items = hasNext ? List.copyOf(fetched.subList(0, page.size())) : List.copyOf(fetched);
		final List<Long> ids = items.stream().map(Deliverable::getId).toList();
		final Map<Long, Integer> versionNos = ids.isEmpty() ? Map.of() : versionRepository.findMaxVersionNoByDeliverableIdIn(ids).stream()
			.collect(Collectors.toMap(DeliverableVersionRepository.VersionNoView::getDeliverableId,
				DeliverableVersionRepository.VersionNoView::getVersionNo));
		final Map<Long, DeliverableApprovalStatus> statuses = ids.isEmpty() ? Map.of()
			: requestRepository.findLatestByDeliverableIdIn(ids).stream()
				.collect(Collectors.toMap(DeliverableApprovalRequest::getDeliverableId, DeliverableApprovalRequest::getStatus));
		final List<DeliverableSummary> summaries = items.stream()
			.map(item -> new DeliverableSummary(
				item.getId(), item.getProjectId(), item.getPhaseId(), item.getTitle(), item.getDescription(),
				versionNos.getOrDefault(item.getId(), 0), statuses.get(item.getId()),
				item.getCreatedAt(), item.getUpdatedAt()))
			.toList();
		final String next = hasNext ? CursorCodec.encode(items.get(items.size() - 1).getId()) : null;
		return new CursorPage<>(summaries, next, hasNext);
	}

	@Transactional(readOnly = true)
	public DeliverableDetail get(final Long viewerId, final Long projectId, final Long deliverableId) {
		requireFeature(viewerId, projectId, false);
		return detailOf(deliverableRepository.findByIdAndProjectId(deliverableId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.DELIVERABLE_NOT_FOUND)));
	}

	private DeliverableApprovalRequest openRequest(
		final AuditActor actor,
		final Deliverable deliverable,
		final DeliverableVersion version,
		final ProjectActor approver
	) {
		requireNoPending(deliverable.getId());
		final DeliverableApprovalRequest request = requestRepository.save(DeliverableApprovalRequest.pending(
			deliverable.getId(), version.getId(), deliverable.getProjectId(), actor.userId(), approver, clock.instant()));
		for (final Long recipientId : holderUserIds(deliverable.getProjectId(), approver)) {
			notificationService.publish(new PublishNotification(
				recipientId,
				actor.userId(),
				NotificationType.APPROVAL_REQUESTED,
				deliverable.getProjectId(),
				NotificationTargetType.DELIVERABLE,
				deliverable.getId(),
				APPROVAL_MESSAGE_KEY,
				Map.of("deliverableTitle", deliverable.getTitle())
			));
		}
		auditLogger.record(actor, AuditAction.DELIVERABLE_APPROVAL_REQUESTED, AuditTargetType.PROJECT, deliverable.getProjectId(),
			AuditChanges.create()
				.value("deliverableId", deliverable.getId())
				.value("requestId", request.getId())
				.value("versionId", version.getId()));
		return request;
	}

	private void requireNoPending(final Long deliverableId) {
		if (requestRepository.existsByDeliverableIdAndStatus(deliverableId, DeliverableApprovalStatus.PENDING)) {
			throw new CustomException(ErrorCode.DELIVERABLE_APPROVAL_PENDING);
		}
	}

	private DeliverableVersion saveVersion(
		final Long deliverableId,
		final int versionNo,
		final String comment,
		final Long fileId,
		final Long createdBy
	) {
		return versionRepository.save(DeliverableVersion.of(
			deliverableId, versionNo, comment, fileId, createdBy, clock.instant()));
	}

	private DeliverableDetail detailOf(final Deliverable deliverable) {
		final List<DeliverableVersion> versions = versionRepository.findAllByDeliverableIdOrderByVersionNoAsc(deliverable.getId());
		final DeliverableApprovalRequest latest = requestRepository.findFirstByDeliverableIdOrderByIdDesc(deliverable.getId())
			.orElse(null);
		final List<DeliverableApprovalHistory> histories = latest == null
			? List.of()
			: historyRepository.findAllByRequestIdOrderByIdAsc(latest.getId());
		return DeliverableDetail.of(deliverable, versions, latest, histories);
	}

	private DeliverableApprovalView viewOf(final DeliverableApprovalRequest request) {
		return new DeliverableApprovalView(request, historyRepository.findAllByRequestIdOrderByIdAsc(request.getId()));
	}

	private Deliverable locked(final Long projectId, final Long deliverableId) {
		return deliverableRepository.findByIdAndProjectIdForUpdate(deliverableId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.DELIVERABLE_NOT_FOUND));
	}

	private DeliverableApprovalRequest lockedRequest(final Long projectId, final Long requestId) {
		return requestRepository.findByIdAndProjectIdForUpdate(requestId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.DELIVERABLE_NOT_FOUND));
	}

	private void requireFeature(final Long userId, final Long projectId, final boolean write) {
		final var project = accessPolicy.getVisibleProject(userId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.DELIVERABLE)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		if (write) {
			accessPolicy.requireWritable(project);
		}
	}

	private void requirePhase(final Long projectId, final Long phaseId) {
		if (phaseId == null) {
			return;
		}
		if (phaseRepository.findByIdAndProjectId(phaseId, projectId).isEmpty()) {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
	}

	private void requireFile(final Long projectId, final Long fileId) {
		if (fileId == null) {
			return;
		}
		if (fileRepository.findByIdAndProjectIdAndDeletedAtIsNull(fileId, projectId).isEmpty()) {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
	}

	private ProjectActor requireGateApprover(final Long projectId) {
		return phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).stream()
			.map(ProjectPhase::getGateApproverActor)
			.filter(java.util.Objects::nonNull)
			.findFirst()
			.orElseThrow(() -> new CustomException(ErrorCode.DELIVERABLE_APPROVER_MISSING));
	}

	private Set<Long> holderUserIds(final Long projectId, final ProjectActor actor) {
		final List<ProjectMember> members = memberRepository.findAllByProjectIdOrderById(projectId);
		if (members.isEmpty()) {
			return Set.of();
		}
		final Map<Long, List<ProjectActor>> actorsByMember = memberActorRepository
			.findAllByProjectMemberIdIn(members.stream().map(ProjectMember::getId).toList()).stream()
			.collect(Collectors.groupingBy(ProjectMemberActor::getProjectMemberId,
				Collectors.mapping(ProjectMemberActor::getActor, Collectors.toList())));
		final Set<Long> holders = new LinkedHashSet<>();
		for (final ProjectMember member : members) {
			final List<ProjectActor> assigned = actorsByMember.get(member.getId());
			final boolean holds = assigned == null || assigned.isEmpty()
				? member.getActor() == actor
				: assigned.contains(actor);
			if (holds) {
				holders.add(member.getUserId());
			}
		}
		return holders;
	}

	private static String required(final String value, final int max) {
		final String trimmed = optional(value, max);
		if (trimmed == null) {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
		return trimmed;
	}

	private static String optional(final String value, final int max) {
		if (value == null || value.isBlank()) {
			return null;
		}
		final String trimmed = value.strip();
		if (trimmed.length() > max) {
			throw new CustomException(ErrorCode.INVALID_DELIVERABLE);
		}
		return trimmed;
	}
}
