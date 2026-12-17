package org.wonik.coreviaai_be.domain.feature.note.dto.request;

/** 폴더 이동. parentId가 null이면 최상위로 옮긴다. */
public record MoveNoteFolderRequest(Long parentId) {
}
