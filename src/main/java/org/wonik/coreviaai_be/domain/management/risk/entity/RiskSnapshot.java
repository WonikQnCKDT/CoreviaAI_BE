package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnore;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트 리스크 분석 결과 스냅샷.
 *
 * 자동 분석과 수동 분석 결과를 저장한다.
 * 한 번 저장된 분석 결과는 변경하지 않는다.
 */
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

    /**
     * 미산정 결과 및 기존 스냅샷은 null.
     */
    @Column(name = "risk_score", precision = 38, scale = 30)
    private BigDecimal riskScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "score_basis")
    private String scoreBasis;

    /**
     * 분석 대상 기간.
     */
    @Column(name = "analysis_start_date")
    private LocalDate analysisStartDate;

    @Column(name = "analysis_end_date")
    private LocalDate analysisEndDate;

    /**
     * 수동 분석을 요청한 PM의 사용자 ID.
     * 자동 분석은 null.
     */
    @Column(name = "analysis_requested_by")
    private Long analysisRequestedBy;

    /**
     * 자동 또는 수동 분석 당시의 엔진 입력.
     *
     * 다른 프로젝트의 공수 계산용 데이터가 포함될 수 있으므로
     * API 응답으로 직접 노출하지 않는다.
     */
    @JsonIgnore
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "analysis_input")
    private String analysisInput;

    /**
     * 기존 생성자 호환.
     */
    public RiskSnapshot(
            final Long projectId,
            final LocalDate baseDate,
            final Instant calculatedAt,
            final String ruleVersion,
            final LocalDate projectPlannedEnd,
            final LocalDate projectExpectedEnd,
            final int projectDelayDays,
            final int taskCount) {

        this(
                projectId,
                baseDate,
                calculatedAt,
                ruleVersion,
                projectPlannedEnd,
                projectExpectedEnd,
                projectDelayDays,
                taskCount,
                null,
                null);
    }

    /**
     * 기존 위험 점수 저장용 생성자 호환.
     */
    public RiskSnapshot(
            final Long projectId,
            final LocalDate baseDate,
            final Instant calculatedAt,
            final String ruleVersion,
            final LocalDate projectPlannedEnd,
            final LocalDate projectExpectedEnd,
            final int projectDelayDays,
            final int taskCount,
            final BigDecimal riskScore,
            final String scoreBasis) {

        this(
                projectId,
                baseDate,
                calculatedAt,
                ruleVersion,
                projectPlannedEnd,
                projectExpectedEnd,
                projectDelayDays,
                taskCount,
                riskScore,
                scoreBasis,
                null,
                null,
                null);
    }

    /**
     * 분석 기간 및 실행 정보를 함께 저장한다.
     */
    public RiskSnapshot(
            final Long projectId,
            final LocalDate baseDate,
            final Instant calculatedAt,
            final String ruleVersion,
            final LocalDate projectPlannedEnd,
            final LocalDate projectExpectedEnd,
            final int projectDelayDays,
            final int taskCount,
            final BigDecimal riskScore,
            final String scoreBasis,
            final RiskAnalysisPeriod analysisPeriod,
            final Long analysisRequestedBy,
            final String analysisInput) {

        if (analysisPeriod != null) {
            analysisPeriod.validateFor(baseDate);
        }

        if (analysisInput != null
                && (analysisPeriod == null || analysisInput.isBlank())) {
            throw new IllegalArgumentException(
                    "분석 입력을 저장하려면 분석 기간과 유효한 입력이 필요합니다.");
        }

        if (analysisRequestedBy != null
                && (analysisRequestedBy <= 0 || analysisInput == null)) {

            throw new IllegalArgumentException(
                    "수동 분석 저장 정보가 올바르지 않습니다.");
        }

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

        if (analysisPeriod != null) {
            this.analysisStartDate =
                    analysisPeriod.startDate();

            this.analysisEndDate =
                    analysisPeriod.endDate();
        }

        this.analysisRequestedBy =
                analysisRequestedBy;

        this.analysisInput =
                analysisInput;
    }

    /** 기존 결과 전용 스냅샷과 재현 가능한 분석을 구분한다. */
    public boolean hasAnalysisInput() {
        return analysisInput != null && !analysisInput.isBlank()
                && analysisStartDate != null && analysisEndDate != null;
    }

    /**
     * 수동 분석 결과인지 구분한다.
     */
    public boolean isManualAnalysis() {
        return analysisRequestedBy != null;
    }
}