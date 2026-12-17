package org.wonik.coreviaai_be.domain.feature.deliverable.service.result;

import java.time.Instant;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.Deliverable;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableVersion;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalAction;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/**
 * 산출물 상세 결과. 멱등 재전송에 최초 응답을 저장해 그대로 돌려주므로 JPA 엔티티를 담지 않는다.
 *
 * @param latestRequest 가장 최근 승인 요청. 없으면 null
 */
public record DeliverableDetail(
	Long id,
	Long projectId,
	Long phaseId,
	String title,
	String description,
	Long createdBy,
	Instant createdAt,
	Instant updatedAt,
	List<Version> versions,
	Approval latestRequest
) {

	public static DeliverableDetail of(
		final Deliverable deliverable,
		final List<DeliverableVersion> versions,
		final DeliverableApprovalRequest latest,
		final List<DeliverableApprovalHistory> histories
	) {
		return new DeliverableDetail(
			deliverable.getId(),
			deliverable.getProjectId(),
			deliverable.getPhaseId(),
			deliverable.getTitle(),
			deliverable.getDescription(),
			deliverable.getCreatedBy(),
			deliverable.getCreatedAt(),
			deliverable.getUpdatedAt(),
			versions.stream().map(Version::of).toList(),
			latest == null ? null : Approval.of(latest, histories)
		);
	}

	/** 산출물 버전 하나. */
	public record Version(Long id, int versionNo, String comment, Long fileId, Long createdBy, Instant createdAt) {

		static Version of(final DeliverableVersion version) {
			return new Version(version.getId(), version.getVersionNo(), version.getComment(), version.getFileId(),
				version.getCreatedBy(), version.getCreatedAt());
		}
	}

	/** 승인 요청 하나와 그 이력. */
	public record Approval(
		Long id,
		Long deliverableId,
		Long deliverableVersionId,
		Long projectId,
		Long requesterUserId,
		ProjectActor approverActor,
		DeliverableApprovalStatus status,
		Instant resolvedAt,
		Instant createdAt,
		List<History> histories
	) {

		static Approval of(final DeliverableApprovalRequest request, final List<DeliverableApprovalHistory> histories) {
			return new Approval(request.getId(), request.getDeliverableId(), request.getDeliverableVersionId(),
				request.getProjectId(), request.getRequesterUserId(), request.getApproverActor(), request.getStatus(),
				request.getResolvedAt(), request.getCreatedAt(), histories.stream().map(History::of).toList());
		}
	}

	/** 승인 요청 이력 한 건. */
	public record History(Long id, DeliverableApprovalAction action, String comment, Long actorUserId, Instant occurredAt) {

		static History of(final DeliverableApprovalHistory history) {
			return new History(history.getId(), history.getAction(), history.getComment(), history.getActorUserId(),
				history.getOccurredAt());
		}
	}
}
