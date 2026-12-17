package org.wonik.coreviaai_be.domain.ai.assistant.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

/**
 * 질문 응답 결과(FR-KB-03). 다음 규칙은 생성할 때 항상 지킨다.
 * <ul>
 *   <li>근거를 찾았으면(found=true) 답이 있고 근거 문서가 1개 이상이다(지라 인수 기준).</li>
 *   <li>근거가 없으면 정해진 안내 문구만 있고, AI가 쓴 글이 아니다(aiGenerated=false).</li>
 * </ul>
 *
 * @param found       근거 문서를 찾아 답했는지
 * @param answer      답. 근거가 없으면 {@link #NO_EVIDENCE_MESSAGE}
 * @param aiGenerated 답이 AI가 쓴 글인지. true면 화면에 'AI 초안'을 표시한다(NFR-10)
 * @param sources     답의 근거 문서
 */
public record AssistantQaResult(boolean found, String answer, boolean aiGenerated, List<KnowledgeEvidence> sources) {

	public static final String NO_EVIDENCE_MESSAGE = "관련 문서 없음";

	public AssistantQaResult {
		sources = sources == null ? List.of() : List.copyOf(sources);
		if (found && (answer == null || answer.isBlank())) {
			throw new IllegalArgumentException("답이 비어 있습니다.");
		}
		if (found && sources.isEmpty()) {
			throw new IllegalArgumentException("근거 문서가 없는 답은 만들 수 없습니다.");
		}
	}

	/** AI가 근거 문서를 보고 답한 경우 */
	public static AssistantQaResult answered(final String answer, final List<KnowledgeEvidence> sources) {
		return new AssistantQaResult(true, answer, true, sources);
	}

	/** 근거 문서가 없거나 AI가 근거를 못 찾은 경우. 추측해서 답하지 않는다. */
	public static AssistantQaResult noEvidence() {
		return new AssistantQaResult(false, NO_EVIDENCE_MESSAGE, false, List.of());
	}
}