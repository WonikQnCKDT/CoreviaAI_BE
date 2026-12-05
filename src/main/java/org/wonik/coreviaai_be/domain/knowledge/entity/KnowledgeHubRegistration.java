package org.wonik.coreviaai_be.domain.knowledge.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.global.common.entity.BaseTimeEntity;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 개인 노트의 지식 허브 등록 요청(FR-KB-05). 노트당 1건이다.
 * 공개 대상은 승인 시점에 만든 버전 스냅샷(approvedVersionId)이다. 승인 뒤 원본을 고치면 changedAfterApproval만 세우고,
 * 재승인 전까지 공개 버전은 바뀌지 않는다.
 */
@Getter
@Entity
@Table(name = "knowledge_hub_registrations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeHubRegistration extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "note_id", nullable = false, unique = true, updatable = false)
	private Long noteId;

	@Column(name = "requester_user_id", nullable = false)
	private Long requesterUserId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 20)
	private KnowledgeRegistrationStatus status;

	@Column(name = "approved_version_id")
	private Long approvedVersionId;

	@Column(name = "changed_after_approval", nullable = false)
	private boolean changedAfterApproval;

	@Column(name = "reject_reason", length = 500)
	private String rejectReason;

	@Column(name = "reviewed_by_user_id")
	private Long reviewedByUserId;

	@Column(name = "reviewed_at")
	private Instant reviewedAt;

	private KnowledgeHubRegistration(final Long noteId, final Long requesterUserId) {
		this.noteId = noteId;
		this.requesterUserId = requesterUserId;
		this.status = KnowledgeRegistrationStatus.PENDING;
	}

	public static KnowledgeHubRegistration request(final Long noteId, final Long requesterUserId) {
		return new KnowledgeHubRegistration(noteId, requesterUserId);
	}

	/** 반려되었거나 공개를 거둔 노트만 다시 요청할 수 있다. */
	public void reRequest() {
		if (status != KnowledgeRegistrationStatus.REJECTED && status != KnowledgeRegistrationStatus.REVOKED) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_INVALID_STATE);
		}
		this.status = KnowledgeRegistrationStatus.PENDING;
		this.rejectReason = null;
		this.changedAfterApproval = false;
	}

	/** 대기 중이거나, 공개 중이지만 원본이 바뀐 상태에서 승인할 수 있다. 승인 시점의 버전을 공개 버전으로 삼는다. */
	public void approve(final Long versionId, final Long reviewerId, final Instant now) {
		if (!isAwaitingDecision()) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_INVALID_STATE);
		}
		this.status = KnowledgeRegistrationStatus.APPROVED;
		this.approvedVersionId = versionId;
		this.changedAfterApproval = false;
		this.reviewedByUserId = reviewerId;
		this.reviewedAt = now;
		this.rejectReason = null;
	}

	public void reject(final Long reviewerId, final String reason, final Instant now) {
		if (status != KnowledgeRegistrationStatus.PENDING) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_INVALID_STATE);
		}
		this.status = KnowledgeRegistrationStatus.REJECTED;
		this.reviewedByUserId = reviewerId;
		this.reviewedAt = now;
		this.rejectReason = reason;
	}

	/** 공개 중인 노트만 공개를 거둘 수 있다. 승인 버전 기록은 이력으로 남긴다. */
	public void revoke(final Long reviewerId, final Instant now) {
		if (status != KnowledgeRegistrationStatus.APPROVED) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_INVALID_STATE);
		}
		this.status = KnowledgeRegistrationStatus.REVOKED;
		this.changedAfterApproval = false;
		this.reviewedByUserId = reviewerId;
		this.reviewedAt = now;
	}

	/** 공개 중 원본이 바뀌었을 때만 표시한다. 대기·반려 상태는 이미 검토 대상이므로 바꾸지 않는다. */
	public void markChangedAfterApproval() {
		if (status == KnowledgeRegistrationStatus.APPROVED) {
			this.changedAfterApproval = true;
		}
	}

	public boolean isPublic() {
		return status == KnowledgeRegistrationStatus.APPROVED;
	}

	public boolean isAwaitingDecision() {
		return status == KnowledgeRegistrationStatus.PENDING
			|| (status == KnowledgeRegistrationStatus.APPROVED && changedAfterApproval);
	}
}
