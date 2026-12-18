package org.wonik.coreviaai_be.domain.feature.deliverable.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 새 버전 추가. 이전 버전은 그대로 둔다. requestId는 같은 추가의 재전송을 식별하는 클라이언트 생성 UUID이며 필수다. */
public record AddDeliverableVersionRequest(
	@NotNull(message = "요청 ID를 확인해 주세요")
	UUID requestId,

	@Size(max = 2000, message = "버전 의견은 2000자 이하로 입력해 주세요")
	String comment,

	@Positive(message = "파일이 올바르지 않습니다")
	Long fileId,

	Boolean requestApproval
) {
	public boolean approvalRequested() {
		return Boolean.TRUE.equals(requestApproval);
	}
}
