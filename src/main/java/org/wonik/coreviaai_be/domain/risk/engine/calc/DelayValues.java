package org.wonik.coreviaai_be.domain.risk.engine.calc;

import java.math.BigDecimal;

/**
 * 업무 단위 지연 지표 D01~D11 (PDF 01 일정 지연 감지).
 *
 * @param d10 잔여 공수 부하율(%). 가용 공수가 0이면 null이며 zeroCapacity가 true다.
 */
public record DelayValues(
        int d01,
        int d02,
        int d03,
        BigDecimal d04,
        BigDecimal d05,
        BigDecimal d06,
        BigDecimal d07,
        BigDecimal d08,
        BigDecimal d09,
        BigDecimal d10,
        boolean zeroCapacity,
        int d11) {
}
