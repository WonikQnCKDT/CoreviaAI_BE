package org.wonik.coreviaai_be.domain.feature.board.service.command;

import java.util.List;

/** 게시글 생성·수정에 공통인 본문. 검증 전 값이다. */
public record SaveBoardPostCommand(String title, String body, Boolean pinned, List<Long> fileIds) {
}
