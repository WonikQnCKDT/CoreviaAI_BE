package org.wonik.coreviaai_be.domain.project.dto.request;

import jakarta.validation.constraints.NotBlank;

public record CreateFileFolderRequest(
	@NotBlank String name,
	Long parentId
) {
}
