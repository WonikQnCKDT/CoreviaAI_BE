package org.wonik.coreviaai_be.domain.feature.board.dto.response;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.board.service.result.BoardPostResult;

public record BoardPostResponse(
	Long id,
	String title,
	String body,
	boolean pinned,
	Long authorUserId,
	List<Long> fileIds,
	long version
) {
	public static BoardPostResponse from(final BoardPostResult result) {
		return new BoardPostResponse(result.id(), result.title(), result.body(), result.pinned(),
			result.authorUserId(), result.fileIds(), result.version());
	}
}
