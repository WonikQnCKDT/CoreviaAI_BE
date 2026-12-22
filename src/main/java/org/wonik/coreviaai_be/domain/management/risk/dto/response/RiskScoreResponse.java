package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;

/** 저장된 점수의 허용된 필드만 반환한다. DB JSON 원문을 전달하지 않는다. */
public record RiskScoreResponse(
	Long projectId,
	Long snapshotId,
	LocalDate baseDate,
	Instant calculatedAt,
	String ruleVersion,
	Integer riskScore,
	Basis scoreBasis,
	RiskDashboardSummary summary,
	java.util.List<RiskTaskDetailResponse> tasks,
	boolean simulationAvailable
) {

	public RiskScoreResponse(Long projectId, Long snapshotId, LocalDate baseDate, Instant calculatedAt,
		String ruleVersion, Integer riskScore, Basis scoreBasis, RiskDashboardSummary summary,
		java.util.List<RiskTaskDetailResponse> tasks) {
		this(projectId, snapshotId, baseDate, calculatedAt, ruleVersion, riskScore, scoreBasis, summary, tasks, false);
	}

	public RiskScoreResponse(Long projectId, Long snapshotId, LocalDate baseDate, Instant calculatedAt,
		String ruleVersion, Integer riskScore, Basis scoreBasis) {
		this(projectId, snapshotId, baseDate, calculatedAt, ruleVersion, riskScore, scoreBasis, null, null);
	}

	/** 제한된 조회에서는 승인 버전/종료일만 표시하여 각 영역 점수의 역산에 필요한 입력을 숨긴다. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Basis(
		String scoreVersion,
		String planVersion,
		LocalDate approvedEnd,
		Integer approvedTasks,
		Integer approvedAssignees,
		Integer approvedMilestones,
		Integer late,
		Integer atRisk,
		Integer behind,
		Integer overloaded,
		BigDecimal peakLoadPct,
		Integer overrunWorkdays,
		Integer lateMilestones,
		Integer affectedSuccessors,
		BigDecimal delayPoints,
		BigDecimal loadPoints,
		BigDecimal impactPoints
	) {
		public static Basis from(final RiskScoreBasis basis, final boolean full) {
			if (basis == null) {
				return null;
			}
			if (!full) {
				return new Basis(basis.scoreVersion(), basis.planVersion(), basis.approvedEnd(),
					null, null, null, null, null, null, null, null, null, null, null, null, null, null);
			}
			return new Basis(basis.scoreVersion(), basis.planVersion(), basis.approvedEnd(),
				basis.approvedTasks(), basis.approvedAssignees(), basis.approvedMilestones(),
				basis.late(), basis.atRisk(), basis.behind(), basis.overloaded(), basis.peakLoadPct(),
				basis.overrunWorkdays(), basis.lateMilestones(), basis.affectedSuccessors(),
				basis.delayPoints(), basis.loadPoints(), basis.impactPoints());
		}
	}
}
