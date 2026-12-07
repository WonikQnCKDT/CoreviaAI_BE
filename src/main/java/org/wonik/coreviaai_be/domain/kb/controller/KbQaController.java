package org.wonik.coreviaai_be.domain.kb.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.kb.dto.request.KbQaRequest;
import org.wonik.coreviaai_be.domain.kb.dto.response.KbQaResponse;
import org.wonik.coreviaai_be.domain.kb.service.KbQaService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/kb/qa")
@RequiredArgsConstructor
public class KbQaController {

	private final KbQaService kbQaService;

	/**
	 * 지식 허브의 승인된 문서를 근거로 질문에 답한다(FR-KB-03). 질문한 사용자가 볼 수 있는 문서만 쓰며,
	 * 답은 AI 초안이라 저장하지 않는다. 근거를 찾지 못하면 found=false와 "관련 문서 없음"을 돌려준다.
	 */
	@PostMapping
	public ApiResponse<KbQaResponse> ask(
		final AuditActor actor,
		@Valid @RequestBody final KbQaRequest request
	) {
		return ApiResponse.success(KbQaResponse.from(kbQaService.ask(actor, request.question())));
	}
}