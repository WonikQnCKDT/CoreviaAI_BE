package org.wonik.coreviaai_be.domain.personal.personalfile.dto.request;

import jakarta.validation.constraints.Positive;

/** 폴더 이동. null이면 폴더 밖으로 옮긴다. */
public record MovePersonalFileRequest(@Positive Long folderId) {
}
