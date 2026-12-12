package org.wonik.coreviaai_be.domain.risk.engine.input;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 엔진이 읽는 업무 한 건. DB 엔티티를 직접 넘기지 않고 계산에 필요한 값만 담는다.
 *
 * @param assigneeId 담당자 ID. null이면 미배정이며 가용 공수가 0으로 계산된다.
 * @param estimatedMd 예상 공수(MD). null이면 0으로 본다.
 * @param progressPercent 진척률 0~100
 */
public record TaskInput(
        long id,
        long projectId,
        Long assigneeId,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal estimatedMd,
        int progressPercent,
        boolean completed) {

    public TaskInput {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("업무 시작일과 종료일은 필수입니다. taskId=" + id);
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("종료일이 시작일보다 빠릅니다. taskId=" + id);
        }
        if (progressPercent < 0 || progressPercent > 100) {
            throw new IllegalArgumentException("진척률은 0~100이어야 합니다. taskId=" + id);
        }
        estimatedMd = estimatedMd == null ? BigDecimal.ZERO : estimatedMd;
    }
}
