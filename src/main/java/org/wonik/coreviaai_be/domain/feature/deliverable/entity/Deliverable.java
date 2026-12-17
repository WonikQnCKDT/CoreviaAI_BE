package org.wonik.coreviaai_be.domain.feature.deliverable.entity;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 산출물 머리글(FR-DOC-05). 본문 버전은 {@link DeliverableVersion}에 쌓이고 이전 버전은 지우지 않는다.
 */
@Getter
@Entity
@Table(name = "deliverables")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Deliverable extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(name = "phase_id", updatable = false)
	private Long phaseId;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "description", length = 4000)
	private String description;

	@Column(name = "created_by", nullable = false, updatable = false)
	private Long createdBy;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	private Deliverable(
		final Long projectId,
		final Long phaseId,
		final String title,
		final String description,
		final Long createdBy
	) {
		this.projectId = projectId;
		this.phaseId = phaseId;
		this.title = title;
		this.description = description;
		this.createdBy = createdBy;
	}

	public static Deliverable of(
		final Long projectId,
		final Long phaseId,
		final String title,
		final String description,
		final Long createdBy
	) {
		return new Deliverable(projectId, phaseId, title, description, createdBy);
	}
}
