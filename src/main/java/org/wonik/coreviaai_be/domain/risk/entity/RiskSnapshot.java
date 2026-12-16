package org.wonik.coreviaai_be.domain.risk.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

	/** 미산정 및 기존 규칙의 이력은 null. 표시 시에만 정수로 반올림한다. */
	@Column(name = "risk_score", precision = 38, scale = 30)
	private BigDecimal riskScore;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "score_basis")
	private String scoreBasis;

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
        this(projectId, baseDate, calculatedAt, ruleVersion, projectPlannedEnd, projectExpectedEnd,
            projectDelayDays, taskCount, null, null);
    }

    public RiskSnapshot(
        final Long projectId, final LocalDate baseDate, final Instant calculatedAt,
        final String ruleVersion, final LocalDate projectPlannedEnd, final LocalDate projectExpectedEnd,
        final int projectDelayDays, final int taskCount, final BigDecimal riskScore, final String scoreBasis
    ) {
		this.projectId = projectId;
		this.baseDate = baseDate;
		this.calculatedAt = calculatedAt;
		this.ruleVersion = ruleVersion;
		this.projectPlannedEnd = projectPlannedEnd;
		this.projectExpectedEnd = projectExpectedEnd;
		this.projectDelayDays = projectDelayDays;
		this.taskCount = taskCount;
		this.riskScore = riskScore;
		this.scoreBasis = scoreBasis;
	}
}
