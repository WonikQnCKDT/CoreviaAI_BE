package org.wonik.coreviaai_be.domain.management.risk.engine.calc;

import java.math.BigDecimal;

/**
 * 업무 단위 지연 지표 D01~D11 (PDF 01 일정 지연 감지, 명세 "일정 지연 감지").
 * 필드 이름은 명세 코드(d01 = D01 ...)와 같다. 계산 방법은 {@link DelayIndicators#compute}를 본다.
 *
 * @param d01 전체 업무 기간(영업일). 계획 시작일과 종료일을 포함한다.
 * @param d02 경과 기간(영업일). 기준일까지 지난 영업일 수. 시작 전이면 0이고, 종료 후에는 d01로 제한된다.
 * @param d03 잔여 기간(영업일). 기준일 다음 날부터 종료일까지의 영업일 수. 시작 전이면 시작일부터 센다.
 * @param d04 기간 경과율(%). d02 ÷ d01 × 100. 계획상 진척률이다.
 * @param d05 진척률 차이(%p). 실제 진척률 − d04. 음수이면 계획보다 늦다.
 * @param d06 완료 환산 공수(MD). 예상 공수 × 실제 진척률 ÷ 100.
 * @param d07 잔여 예상 공수(MD). 예상 공수 − d06.
 * @param d08 잔여 가용 공수(MD). 남은 계획 기간 중 담당자가 같은 프로젝트에서 먼저 맡은 업무에 쓰지 않는 영업일 수. 하루 1MD로 본다.
 * @param d09 공수 부족량(MD). d07 − d08. 양수이면 부족, 음수이면 여유다.
 * @param d10 잔여 공수 부하율(%). d07 ÷ d08 × 100. d08이 0이면 null이며 zeroCapacity가 true다.
 *            잔여 공수도 0이면 가용 공수가 없어도 0으로 둔다.
 * @param zeroCapacity d08이 0이라 d10을 계산할 수 없는 경우 true. 화면에서는 "가용 공수 없음"으로 표시한다.
 * @param d11 마감 경과일(영업일). 종료일 다음 날부터 기준일까지. 마감 전과 당일은 0이다. 주말은 세지 않는다.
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
