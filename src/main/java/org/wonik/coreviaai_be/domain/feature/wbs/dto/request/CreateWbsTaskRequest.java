package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskAttributes;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskPriority;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.TaskType;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.CreateWbsTaskCommand;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 작업·하위작업 등록. parentTaskId를 비우면 최상위 작업, 넣으면 그 작업의 하위작업이 된다.
 * 예상 공수는 인일, 소수 첫째 자리까지(NUMERIC(6,1)).
 * 업무 상세 필드(FR-TSK-01) taskType·priority·completionCriteria는 선택이며, 비우면 TASK·MEDIUM·없음으로 등록한다.
 * requestId는 같은 등록의 재전송을 식별하는 클라이언트 생성 UUID이며 필수다.
 */
public record CreateWbsTaskRequest(
	@NotNull(message = "요청 ID를 확인해 주세요")
	UUID requestId,

	@Positive(message = "단계 ID를 확인해 주세요")
	Long phaseId,

	@Positive(message = "상위 작업 ID를 확인해 주세요")
	Long parentTaskId,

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

	@DecimalMin(value = "0.1", message = "예상 공수는 0.1인일 이상이어야 합니다")
	@Digits(integer = 5, fraction = 1, message = "예상 공수는 99999.9인일 이하, 소수 첫째 자리까지 입력해 주세요")
	BigDecimal estimatedEffort,

	TaskType taskType,

	TaskPriority priority,

	@Size(max = WbsTask.COMPLETION_CRITERIA_MAX_LENGTH, message = "완료 조건은 2000자 이하로 입력해 주세요")
	String completionCriteria,
	@Positive(message = "예상 시간은 0보다 커야 합니다")
	@DecimalMax(value = "799999.2", message = "예상 시간은 799999.2시간 이하로 입력해 주세요")
	@Digits(integer = 6, fraction = 30, message = "예상 시간은 소수 30자리까지 입력해 주세요")
	BigDecimal estimatedHours
) {
	/** 기존 MD 기반 호출부 호환용. */
	public CreateWbsTaskRequest(
		UUID requestId,
		Long phaseId,
		Long parentTaskId,
		String name,
		String description,
		Long assigneeUserId,
		List<@NotNull @Positive(message = "담당자 ID를 확인해 주세요") Long> assigneeUserIds,
		LocalDate startDate,
		LocalDate endDate,
		BigDecimal estimatedEffort,
		TaskType taskType,
		TaskPriority priority,
		String completionCriteria
	) {
		this(requestId, phaseId, parentTaskId, name, description, assigneeUserId, assigneeUserIds, startDate, endDate, estimatedEffort, taskType, priority, completionCriteria, null);
	}


	public CreateWbsTaskCommand toCommand() {
		final TaskAttributes attributes = new TaskAttributes(
			taskType == null ? TaskAttributes.DEFAULT.taskType() : taskType,
			priority == null ? TaskAttributes.DEFAULT.priority() : priority,
			DraftText.trimToNull(completionCriteria));
		return new CreateWbsTaskCommand(phaseId, parentTaskId, new TaskDetails(name.strip(), DraftText.trimToNull(description),
			assignees(), startDate, endDate, estimatedEffort, estimatedHours), attributes);
	}

	@AssertTrue(message = "예상 시간과 예상 MD는 동시에 입력할 수 없습니다")
	public boolean isEffortInputExclusive() {
		return estimatedHours == null || estimatedEffort == null;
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
