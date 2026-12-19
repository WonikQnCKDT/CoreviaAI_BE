package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

/**
 * 프로젝트 종합 위험 점수 S1 (30/25/45).
 * 승인 계획의 분모와 동일 스냅샷에서 집계한 수치를 입력받는다.
 * 조회 기간 변경, DB 저장, 선후행 탐색, 권한 판정은 호출 계층의 책임이다.
 */
public final class RiskScoreCalculator {

    public static final String SCORE_VERSION = "S1";
    private static final MathContext PRECISION = MathContext.DECIMAL128;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal FIFTY = BigDecimal.valueOf(50);
    private static final int[] END_POINTS = {0, 10, 15, 20, 25};

    private RiskScoreCalculator() {
    }

    /** 스냅샷 NUMERIC 저장 정밀도와 모든 조회/시뮬레이션 표시 기준을 통일한다. */
    public static BigDecimal storageScore(final BigDecimal score) {
        return score == null ? null : score.setScale(30, RoundingMode.HALF_UP);
    }

    /** 원점수/순위 산정에는 관여하지 않는 공통 표시용 반올림. */
    public static Integer displayScore(final BigDecimal score) {
        final BigDecimal normalized = storageScore(score);
        return normalized == null ? null : normalized.setScale(0, RoundingMode.HALF_UP).intValueExact();
    }

    public record Input(
            int approvedTasks,
            int approvedAssignees,
            int approvedMilestones,
            int late,
            int atRisk,
            int behind,
            int overloaded,
            BigDecimal peakLoadPct,
            int overrunWorkdays,
            int lateMilestones,
            int affectedSuccessors) {

        public Input {
            Objects.requireNonNull(peakLoadPct, "peakLoadPct");
            if (approvedTasks < 0 || approvedAssignees < 0 || approvedMilestones < 0
                    || late < 0 || atRisk < 0 || behind < 0 || overloaded < 0
                    || peakLoadPct.signum() < 0 || overrunWorkdays < 0
                    || lateMilestones < 0 || affectedSuccessors < 0) {
                throw new IllegalArgumentException("Risk score inputs must be non-negative");
            }
        }
    }

    public record Score(BigDecimal delayPoints, BigDecimal loadPoints, BigDecimal impactPoints,
                        BigDecimal total) {

        public int displayScore() {
            return RiskScoreCalculator.displayScore(total);
        }
    }

    /**
     * 업무/담당자 기준 분모가 0이면 미산정으로 구분한다.
     * 승인 계획상 마일스톤이 없으면 해당 항목은 0점으로 처리한다.
     * 업무별 첫 판정과 중복 제거한 ID 집합의 크기는 호출자가 제공한다.
     */
    public static Optional<Score> calculate(final Input input) {
        Objects.requireNonNull(input, "input");
        if (input.approvedTasks() == 0 || input.approvedAssignees() == 0) {
            return Optional.empty();
        }

        BigDecimal weightedDelay = BigDecimal.valueOf(input.late())
                .add(BigDecimal.valueOf(input.atRisk()).multiply(new BigDecimal("0.7")))
                .add(BigDecimal.valueOf(input.behind()).multiply(new BigDecimal("0.3")));
        BigDecimal delay = points(30, weightedDelay, input.approvedTasks());

        BigDecimal load = points(15, BigDecimal.valueOf(input.overloaded()), input.approvedAssignees())
                .add(clamp(input.peakLoadPct().subtract(HUNDRED).divide(FIFTY, PRECISION))
                        .multiply(BigDecimal.TEN));

        BigDecimal milestone = input.approvedMilestones() == 0 ? BigDecimal.ZERO
                : points(10, BigDecimal.valueOf(input.lateMilestones()), input.approvedMilestones());
        BigDecimal impact = BigDecimal.valueOf(END_POINTS[Math.min(input.overrunWorkdays(), 4)])
                .add(milestone)
                .add(points(10, BigDecimal.valueOf(input.affectedSuccessors()), input.approvedTasks()));

        return Optional.of(new Score(delay, load, impact, delay.add(load).add(impact)));
    }

    private static BigDecimal points(final int max, final BigDecimal numerator, final int denominator) {
        return clamp(numerator.divide(BigDecimal.valueOf(denominator), PRECISION))
                .multiply(BigDecimal.valueOf(max));
    }

    private static BigDecimal clamp(final BigDecimal value) {
        return value.max(BigDecimal.ZERO).min(BigDecimal.ONE);
    }
}
