package org.wonik.coreviaai_be.domain.ai.assistant.dto.response;

import java.util.List;

import org.wonik.coreviaai_be.domain.ai.assistant.service.result.AssistantResult;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

/**
 * AI 도우미 응답. mode로 어떤 경로로 답했는지 화면에 알린다.
 * SUMMARY: 현재 노트 요약(근거는 현재 노트 자체라 sources는 비어 있다)
 * KB_ANSWER: 지식 허브 승인 문서 근거 답변
 * NO_EVIDENCE: 근거를 찾지 못함(추측 답변 없음)
 */
public record AssistantResponse(
	String mode,
	boolean found,
	String answer,
	boolean aiGenerated,
	List<Source> sources
) {

	public static AssistantResponse from(final AssistantResult result) {
		return new AssistantResponse(result.mode().name(), result.found(), result.answer(), result.aiGenerated(),
			result.sources().stream().map(Source::from).toList());
	}

	/** 근거 지식 허브 문서. 본문은 내려주지 않는다. */
	public record Source(Long registrationId, int versionNo, String title) {

		static Source from(final KnowledgeEvidence evidence) {
			return new Source(evidence.registrationId(), evidence.versionNo(), evidence.title());
		}
	}
}
