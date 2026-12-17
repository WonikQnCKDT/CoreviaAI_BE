package org.wonik.coreviaai_be.domain.management.risk.engine.input;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 가상 시뮬레이션의 추가 지원 공수 입력.
 *
 * 기존 담당자의 잔여 업무 일부를
 * 지원 담당자가 분담하는 조건이다.
 *
 * 실제 WBS나 담당자 배정을 수정하지 않는다.
 *
 * @param taskId 지원 대상 업무 ID
 * @param personId 지원 담당자 ID
 * @param startDate 지원 시작 예정일
 * @param md 전체 지원 공수
 */
public record SupportAllocation(
        long taskId,
        long personId,
        LocalDate startDate,
        BigDecimal md) {

    public SupportAllocation {

        if (taskId == 0) {

            throw new IllegalArgumentException(
                    "지원 대상 업무 ID가 올바르지 않습니다.");
        }

        if (personId <= 0) {

            throw new IllegalArgumentException(
                    "지원 담당자 ID가 올바르지 않습니다.");
        }

        if (startDate == null) {

            throw new IllegalArgumentException(
                    "지원 시작일은 필수입니다.");
        }

        if (md == null
                || md.signum() <= 0
                || md.compareTo(
                        new BigDecimal("90")) > 0
                || md.stripTrailingZeros().scale() > 2) {

            throw new IllegalArgumentException(
                    "지원 공수는 0보다 크고 90MD 이하이며 "
                    + "소수점 둘째 자리까지 허용합니다.");
        }
    }
}