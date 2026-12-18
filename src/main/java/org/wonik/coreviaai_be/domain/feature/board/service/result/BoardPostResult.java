package org.wonik.coreviaai_be.domain.feature.board.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPost;

public record BoardPostResult(
	Long id,
	String title,
	String body,
	boolean pinned,
	Long authorUserId,
	List<Long> fileIds,
	long version
) {
	public static BoardPostResult of(final BoardPost post, final List<Long> fileIds) {
		return new BoardPostResult(post.getId(), post.getTitle(), post.getBody(), post.isPinned(),
			post.getAuthorUserId(), List.copyOf(fileIds), post.getVersion());
	}
}
