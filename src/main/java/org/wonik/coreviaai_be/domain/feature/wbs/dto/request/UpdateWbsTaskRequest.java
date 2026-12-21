package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.UpdateWbsTaskCommand;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 작업·하위작업 기본 필드 수정. 시간이 비어 있으면 기존 공수를 유지한다. 삭제는 clearEstimatedHours=true.
 * 하위작업이 있는 작업의 기간은 하위작업 기간으로 산출되므로 조회한 값을 그대로 보내야 한다(다르면 400).
 * version은 조회 응답 값이며, 그 사이 다른 변경이 있었으면 409로 거부한다.
 */
public record UpdateWbsTaskRequest(
	@Positive(message = "단계 ID를 확인해 주세요")
	Long phaseId,

	@NotBlank(message = "작업명을 입력해 주세요")
	@Size(max = WbsTask.NAME_MAX_LENGTH, message = "작업명은 200자 이하로 입력해 주세요")
	String name,

	@Size(max = WbsTask.DESCRIPTION_MAX_LENGTH, message = "작업 설명은 2000자 이하로 입력해 주세요")
	String description,

	@Positive(message = "담당자 ID를 확인해 주세요")
	Long assigneeUserId,

	@Size(max = 100, message = "담당자는 100명 이하로 지정해 주세요")
	List<@NotNull @Positive(message = "담당자 ID를 확인해 주세요") Long> assigneeUserIds,

	@NotNull(message = "시작일을 입력해 주세요")
	LocalDate startDate,

	@NotNull(message = "종료일을 입력해 주세요")
	LocalDate endDate,

	@Null(message = "MD를 직접 지정할 수 없습니다. 예상 시간(estimatedHours)을 입력해 주세요")
	BigDecimal estimatedEffort,

	@NotNull(message = "수정할 작업의 version을 입력해 주세요")
	@PositiveOrZero(message = "version은 0 이상이어야 합니다")
	Long version,
	@Positive(message = "예상 시간은 0보다 커야 합니다")
	@DecimalMax(value = "799999.2", message = "예상 시간은 799999.2시간 이하로 입력해 주세요")
	@Digits(integer = 6, fraction = 30, message = "예상 시간은 소수 30자리까지 입력해 주세요")
	BigDecimal estimatedHours,

	Boolean clearEstimatedHours
) {
	public UpdateWbsTaskCommand toCommand() {
		return new UpdateWbsTaskCommand(phaseId, new TaskDetails(name.strip(), DraftText.trimToNull(description),
			assignees(), startDate, endDate, null, estimatedHours), version,
			estimatedHours == null && !Boolean.TRUE.equals(clearEstimatedHours));
	}

	@AssertTrue(message = "예상 시간 입력과 삭제는 동시에 요청할 수 없습니다")
	public boolean isHoursChangeValid() {
		return estimatedHours == null || !Boolean.TRUE.equals(clearEstimatedHours);
	}

	@AssertTrue(message = "담당자 ID를 중복 지정할 수 없습니다")
	public boolean hasUniqueAssigneeUserIds() {
		return assigneeUserIds == null || new HashSet<>(assigneeUserIds).size() == assigneeUserIds.size();
	}

	private Set<Long> assignees() {
		if (assigneeUserIds != null) {
			return Set.copyOf(assigneeUserIds);
		}
		return assigneeUserId == null ? Set.of() : Set.of(assigneeUserId);
	}
}
