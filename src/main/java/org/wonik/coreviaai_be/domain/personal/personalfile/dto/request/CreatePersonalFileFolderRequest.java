package org.wonik.coreviaai_be.domain.personal.personalfile.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/** 개인 폴더 만들기. parentId를 비우면 최상위 폴더다(프로젝트 폴더 요청과 같은 형식). */
public record CreatePersonalFileFolderRequest(
	@NotBlank String name,
	@Positive Long parentId
) {
}
