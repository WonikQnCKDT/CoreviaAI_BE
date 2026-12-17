package org.wonik.coreviaai_be.domain.management.risk.engine.result;

import java.math.BigDecimal;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

/**
 * 담당자 한 명의 과부하 결과. 여러 프로젝트를 합산한 값이므로 개인 단위 정보다.
 * 화면과 보고서에 노출하는 범위는 별도 권한 규칙으로 제한해야 한다.
 */
public record PersonLoadResult(
        long personId,
        BigDecimal w01,
        BigDecimal w02,
        BigDecimal w03,
        BigDecimal w04,
        OverloadJudge.Judgment judgment) {
}
