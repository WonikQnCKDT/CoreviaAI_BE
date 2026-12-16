package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 지표 계산 결과 한 벌(risk_snapshot). 한 번 저장하면 고치지 않는 이력이다. */
@Getter
@Entity
@Table(name = "risk_snapshot")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskSnapshot {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Column(name = "base_date", nullable = false)
	private LocalDate baseDate;

	@Column(name = "calculated_at", nullable = false)
	private Instant calculatedAt;

	@Column(name = "rule_version", nullable = false, length = 20)
	private String ruleVersion;

	@Column(name = "project_planned_end", nullable = false)
	private LocalDate projectPlannedEnd;

	@Column(name = "project_expected_end", nullable = false)
	private LocalDate projectExpectedEnd;

	@Column(name = "project_delay_days", nullable = false)
	private int projectDelayDays;

	@Column(name = "task_count", nullable = false)
	private int taskCount;

	public RiskSnapshot(
		final Long projectId,
		final LocalDate baseDate,
		final Instant calculatedAt,
		final String ruleVersion,
		final LocalDate projectPlannedEnd,
		final LocalDate projectExpectedEnd,
		final int projectDelayDays,
		final int taskCount
	) {
		this.projectId = projectId;
		this.baseDate = baseDate;
		this.calculatedAt = calculatedAt;
		this.ruleVersion = ruleVersion;
		this.projectPlannedEnd = projectPlannedEnd;
		this.projectExpectedEnd = projectExpectedEnd;
		this.projectDelayDays = projectDelayDays;
		this.taskCount = taskCount;
	}
}
