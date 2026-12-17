package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;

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

/** 업무 한 건의 지연·파급효과 결과(task_risk_result). 스냅샷에 속한다. */
@Getter
@Entity
@Table(name = "task_risk_result")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskTaskResult {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "snapshot_id", nullable = false)
	private Long snapshotId;

	@Column(name = "task_id", nullable = false)
	private Long taskId;

	@Column(name = "d01_workdays", nullable = false)
	private int d01;

	@Column(name = "d02_workdays", nullable = false)
	private int d02;

	@Column(name = "d03_workdays", nullable = false)
	private int d03;

	@Column(name = "d04_progress_rate", nullable = false, precision = 10, scale = 2)
	private BigDecimal d04;

	@Column(name = "d05_progress_gap", nullable = false, precision = 10, scale = 2)
	private BigDecimal d05;

	@Column(name = "d06_reference_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal d06;

	@Column(name = "d07_remaining_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal d07;

	@Column(name = "d08_available_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal d08;

	@Column(name = "d09_shortfall_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal d09;

	@Column(name = "d10_load_rate", precision = 10, scale = 2)
	private BigDecimal d10;

	@Column(name = "d11_overdue_days", nullable = false)
	private int d11;

	@Column(name = "zero_capacity", nullable = false)
	private boolean zeroCapacity;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "delay_judgment", nullable = false, length = 30)
	private DelayJudgment delayJudgment;

	@Column(name = "i01_expected_md", nullable = false)
	private int i01;

	@Column(name = "i02_expected_finish", nullable = false)
	private LocalDate i02;

	@Column(name = "i03_delay_workdays", nullable = false)
	private int i03;

	@Column(name = "i06_affected_successors", nullable = false)
	private int i06;

	@Column(name = "i07_affected_milestones", nullable = false)
	private int i07;

	@Column(name = "i05_inbound_delay_workdays", nullable = false)
	private int i05Inbound;

	@Column(name = "i12_path_overrun_workdays", nullable = false)
	private int i12;

	@Column(name = "i14_self_delay_workdays", nullable = false)
	private int i14;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "impact_cause", nullable = false, length = 30)
	private ImpactCause impactCause;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "impact_status", nullable = false, length = 30)
	private ImpactStatus impactStatus;

	public RiskTaskResult(
		final Long snapshotId,
		final Long taskId,
		final DelayJudgment delayJudgment,
		final ImpactStatus impactStatus,
		final int d01, final int d02, final int d03,
		final BigDecimal d04, final BigDecimal d05, final BigDecimal d06, final BigDecimal d07,
		final BigDecimal d08, final BigDecimal d09, final BigDecimal d10,
		final boolean zeroCapacity, final int d11,
		final int i01, final LocalDate i02, final int i03, final int i06, final int i07,
		final int i05Inbound, final int i12, final int i14, final ImpactCause impactCause
	) {
		this.snapshotId = snapshotId;
		this.taskId = taskId;
		this.delayJudgment = delayJudgment;
		this.impactStatus = impactStatus;
		this.d01 = d01;
		this.d02 = d02;
		this.d03 = d03;
		this.d04 = d04;
		this.d05 = d05;
		this.d06 = d06;
		this.d07 = d07;
		this.d08 = d08;
		this.d09 = d09;
		this.d10 = d10;
		this.zeroCapacity = zeroCapacity;
		this.d11 = d11;
		this.i01 = i01;
		this.i02 = i02;
		this.i03 = i03;
		this.i06 = i06;
		this.i07 = i07;
		this.i05Inbound = i05Inbound;
		this.i12 = i12;
		this.i14 = i14;
		this.impactCause = impactCause;
	}
}
