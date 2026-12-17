package org.wonik.coreviaai_be.domain.feature.board.dto.request;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.board.service.command.SaveBoardPostCommand;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record UpdateBoardPostRequest(
	@NotNull @PositiveOrZero Long version,
	String title,
	String body,
	Boolean pinned,
	List<Long> fileIds
) {
	public SaveBoardPostCommand toCommand() {
		return new SaveBoardPostCommand(title, body, pinned, fileIds);
	}
}
