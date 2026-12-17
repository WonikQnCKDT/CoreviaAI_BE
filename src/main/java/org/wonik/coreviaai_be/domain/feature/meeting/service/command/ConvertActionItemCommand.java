package org.wonik.coreviaai_be.domain.feature.meeting.service.command;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 액션아이템 업무 전환 입력. 기한은 필수다.
 *
 * @param version         요청자가 본 회의록 version(낡았으면 409)
 * @param estimatedEffort 예상 공수(인일). null이면 미정
 */
public record ConvertActionItemCommand(
	Long version,
	Long assigneeUserId,
	LocalDate dueDate,
	BigDecimal estimatedEffort,
	Long phaseId
) {
}
