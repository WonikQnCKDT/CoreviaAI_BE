package org.wonik.coreviaai_be.domain.board.dto.request;

import java.util.List;

import org.wonik.coreviaai_be.domain.board.service.command.SaveBoardPostCommand;

public record SaveBoardPostRequest(String title, String body, Boolean pinned, List<Long> fileIds) {
	public SaveBoardPostCommand toCommand() {
		return new SaveBoardPostCommand(title, body, pinned, fileIds);
	}
}
