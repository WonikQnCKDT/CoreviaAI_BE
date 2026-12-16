package org.wonik.coreviaai_be.domain.project.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateFileFolderRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	@NotBlank String name,
	Long parentId
) {
}
