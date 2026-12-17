package org.wonik.coreviaai_be.domain.feature.meeting.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.feature.meeting.service.command.ConvertActionItemCommand;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;

/**
 * 액션아이템 → 업무 전환 요청(FR-DOC-03). 기한은 필수이고, 예상 공수는 비우거나 0.1인일 단위로 보낸다.
 */
public record ConvertActionItemRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	@NotNull @PositiveOrZero Long version,
	@Positive Long assigneeUserId,
	@NotNull LocalDate dueDate,
	@DecimalMin("0.1") @Digits(integer = 3, fraction = 1) BigDecimal estimatedEffort,
	@Positive Long phaseId
) {
	public ConvertActionItemCommand toCommand() {
		return new ConvertActionItemCommand(version, assigneeUserId, dueDate, estimatedEffort, phaseId);
	}
}
