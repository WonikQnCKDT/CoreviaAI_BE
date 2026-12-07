package org.wonik.coreviaai_be.domain.kb.dto.response;

import java.util.List;

import org.wonik.coreviaai_be.domain.kb.service.result.KbEvidence;
import org.wonik.coreviaai_be.domain.kb.service.result.KbQaResult;

/**
 * 질문 응답 결과(FR-KB-03). aiGenerated가 true면 AI가 쓴 초안이므로 화면에 'AI 초안'을 표시한다(NFR-10).
 * 근거를 못 찾으면 found=false이고 answer는 "관련 문서 없음"이다.
 */
public record KbQaResponse(
	boolean found,
	String answer,
	boolean aiGenerated,
	List<SourceResponse> sources
) {

	public static KbQaResponse from(final KbQaResult result) {
		return new KbQaResponse(result.found(), result.answer(), result.aiGenerated(),
			result.sources().stream().map(SourceResponse::from).toList());
	}

	/** 근거 문서. 본문은 내려주지 않고, 화면이 링크를 만들 수 있는 번호·버전·제목만 준다. */
	public record SourceResponse(Long registrationId, int versionNo, String title) {

		static SourceResponse from(final KbEvidence evidence) {
			return new SourceResponse(evidence.registrationId(), evidence.versionNo(), evidence.title());
		}
	}
}
