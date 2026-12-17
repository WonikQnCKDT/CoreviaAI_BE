package org.wonik.coreviaai_be.domain.ai.assistant.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.AssistantQaResult;

/**
 * AI 도우미 결과. 규칙: found=true이면 답이 있고, KB_ANSWER면 근거 문서가 1개 이상이다.
 * NO_EVIDENCE는 AI가 쓴 글이 아니다(aiGenerated=false).
 */
public record AssistantResult(Mode mode, boolean found, String answer, boolean aiGenerated, List<KnowledgeEvidence> sources) {

	public enum Mode { SUMMARY, KB_ANSWER, NO_EVIDENCE }

	public AssistantResult {
		sources = sources == null ? List.of() : List.copyOf(sources);
		if (found && (answer == null || answer.isBlank())) {
			throw new IllegalArgumentException("답이 비어 있습니다.");
		}
		if (mode == Mode.KB_ANSWER && found && sources.isEmpty()) {
			throw new IllegalArgumentException("지식 허브 답에는 근거 문서가 필요합니다.");
		}
	}

	public static AssistantResult summary(final String answer) {
		return new AssistantResult(Mode.SUMMARY, true, answer, true, List.of());
	}

	public static AssistantResult noSummaryContent() {
		return new AssistantResult(Mode.NO_EVIDENCE, false, "요약할 내용이 없습니다.", false, List.of());
	}

	public static AssistantResult fromKb(final AssistantQaResult result) {
		if (!result.found()) {
			return new AssistantResult(Mode.NO_EVIDENCE, false, result.answer(), false, List.of());
		}
		return new AssistantResult(Mode.KB_ANSWER, true, result.answer(), result.aiGenerated(), result.sources());
	}
}
