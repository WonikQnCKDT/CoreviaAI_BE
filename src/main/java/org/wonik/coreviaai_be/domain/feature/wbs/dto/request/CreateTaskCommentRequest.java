package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/** 코멘트 최초 등록. requestId는 같은 등록의 재전송을 식별하는 클라이언트 생성 UUID이며 필수다. 수정에는 쓰지 않는다. */
public record CreateTaskCommentRequest(
	@NotNull UUID requestId,
	@NotNull String content,
	List<Long> mentionUserIds
) {
}
