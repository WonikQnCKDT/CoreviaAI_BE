package org.wonik.coreviaai_be.domain.feature.wbs.controller;

import java.math.BigDecimal;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.EffortHours;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 사용자 입력 미리보기 전용. 프로젝트 조회, 업무 저장 및 리스크 재계산 없이 동일한 환산식을 적용한다. */
@RestController
public class EffortPreviewController {
	public record Input(
		@NotNull @Positive @DecimalMax("799999.2") @Digits(integer = 6, fraction = 30) BigDecimal estimatedHours
	) {
	}

	public record Preview(BigDecimal estimatedHours, BigDecimal estimatedEffort) {
	}

	@PostMapping("/api/me/effort-preview")
	public ApiResponse<Preview> preview(@Valid @RequestBody final Input input) {
		return ApiResponse.success(new Preview(input.estimatedHours(), EffortHours.toMd(input.estimatedHours())));
	}
}
