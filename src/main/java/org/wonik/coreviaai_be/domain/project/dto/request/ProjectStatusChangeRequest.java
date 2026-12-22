package org.wonik.coreviaai_be.domain.project.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 프로젝트 완료·다시 진행 요청(SCRUM-133). 화면이 읽은 프로젝트 version으로 동시 수정을 막는다. */
public record ProjectStatusChangeRequest(
	@NotNull(message = "프로젝트 버전을 확인해 주세요")
	@PositiveOrZero(message = "프로젝트 버전을 확인해 주세요")
	Long version
) {
}
