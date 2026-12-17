package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/** 코멘트 등록·수정. mentionUserIds가 없으면 멘션은 없다. */
public record SaveTaskCommentRequest(
	@NotNull String content,
	List<Long> mentionUserIds
) {
}
