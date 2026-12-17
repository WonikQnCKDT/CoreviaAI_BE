package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 프로젝트별 최신 스냅샷 포인터(project_risk_latest). 조회는 이 행이 가리키는 스냅샷을 읽는다. */
@Getter
@Entity
@Table(name = "project_risk_latest")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectRiskLatest {

	@Id
	@Column(name = "project_id")
	private Long projectId;

	@Column(name = "snapshot_id", nullable = false)
	private Long snapshotId;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public ProjectRiskLatest(final Long projectId, final Long snapshotId, final Instant updatedAt) {
		this.projectId = projectId;
		this.snapshotId = snapshotId;
		this.updatedAt = updatedAt;
	}

	public void moveTo(final Long newSnapshotId, final Instant at) {
		this.snapshotId = newSnapshotId;
		this.updatedAt = at;
	}
}
