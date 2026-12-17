package org.wonik.coreviaai_be.domain.feature.deliverable.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 산출물 버전. 추가만 하며 이전 버전은 남긴다. */
@Getter
@Entity
@Table(name = "deliverable_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliverableVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "deliverable_id", nullable = false, updatable = false)
	private Long deliverableId;

	@Column(name = "version_no", nullable = false, updatable = false)
	private int versionNo;

	@Column(name = "comment", length = 2000, updatable = false)
	private String comment;

	@Column(name = "file_id", updatable = false)
	private Long fileId;

	@Column(name = "created_by", nullable = false, updatable = false)
	private Long createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private DeliverableVersion(
		final Long deliverableId,
		final int versionNo,
		final String comment,
		final Long fileId,
		final Long createdBy,
		final Instant createdAt
	) {
		this.deliverableId = deliverableId;
		this.versionNo = versionNo;
		this.comment = comment;
		this.fileId = fileId;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public static DeliverableVersion of(
		final Long deliverableId,
		final int versionNo,
		final String comment,
		final Long fileId,
		final Long createdBy,
		final Instant createdAt
	) {
		return new DeliverableVersion(deliverableId, versionNo, comment, fileId, createdBy, createdAt);
	}
}
