package org.wonik.coreviaai_be.domain.feature.note.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateNoteFolderRequest(
	@NotNull(message = "요청 ID를 확인해 주세요") UUID requestId,
	Long parentId,

	@NotBlank(message = "폴더 이름을 입력해 주세요")
	@Size(max = 100, message = "폴더 이름은 100자 이하로 입력해 주세요")
	String name
) {
}
