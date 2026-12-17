package org.wonik.coreviaai_be.domain.feature.deliverable.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 산출물 등록. 버전 1을 함께 만들고, requestApproval이 true면 최신 버전의 승인 요청을 연다. */
public record CreateDeliverableRequest(
	@NotBlank(message = "산출물 제목을 입력해 주세요")
	@Size(max = 200, message = "산출물 제목은 200자 이하로 입력해 주세요")
	String title,

	@Size(max = 4000, message = "산출물 설명은 4000자 이하로 입력해 주세요")
	String description,

	@Positive(message = "단계가 올바르지 않습니다")
	Long phaseId,

	@Positive(message = "파일이 올바르지 않습니다")
	Long fileId,

	Boolean requestApproval
) {
	public boolean approvalRequested() {
		return Boolean.TRUE.equals(requestApproval);
	}
}
