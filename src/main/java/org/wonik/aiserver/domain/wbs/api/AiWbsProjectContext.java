package org.wonik.aiserver.domain.wbs.api;

import java.time.LocalDate;
import java.util.List;

/**
 * WBS 초안 요청의 projectContext. 기간은 YYYY-MM-DD이고 프로젝트 기간이 선택 입력이라(FR-PRJ-01) null일 수 있다.
 * 제약조건이 없으면 빈 배열이다. 진행 방식(methodology)은 더 이상 쓰지 않아 담지 않는다.
 */
public record AiWbsProjectContext(LocalDate startDate, LocalDate endDate, List<String> constraints) {
}
