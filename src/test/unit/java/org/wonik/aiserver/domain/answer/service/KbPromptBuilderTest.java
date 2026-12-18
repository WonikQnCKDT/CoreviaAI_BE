package org.wonik.aiserver.domain.answer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class KbPromptBuilderTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final KbPromptBuilder builder = new KbPromptBuilder(jsonMapper);

	@Test
	void systemPromptIsFixedAndHasCoreRules() {
		final String first = builder.systemPrompt();

		assertThat(builder.systemPrompt()).isEqualTo(first);
		assertThat(first).contains("documents에 적힌 내용만", "found", "usedDocumentIds", "지어내지 않는다");
	}

	@Test
	void userPromptContainsQuestionAndDocumentsAsJson() {
		final AiKbAnswerRequest request = new AiKbAnswerRequest("배포 일정은 언제야?",
			List.of(new AiKbDocument(12L, "릴리스 규칙", "정기 배포는 매주 목요일이다.")));

		final JsonNode data = parse(builder.userPrompt(request));

		assertThat(data.get("question").asString()).isEqualTo("배포 일정은 언제야?");
		assertThat(data.get("documents")).hasSize(1);
		final JsonNode document = data.get("documents").get(0);
		assertThat(document.get("documentId").asLong()).isEqualTo(12L);
		assertThat(document.get("title").asString()).isEqualTo("릴리스 규칙");
		assertThat(document.get("content").asString()).isEqualTo("정기 배포는 매주 목요일이다.");
		assertThat(document.get("truncated").asBoolean()).isFalse();
	}

	@Test
	void cutsLongContentAndMarksItTruncated() {
		final String longContent = "가".repeat(KbPromptBuilder.MAX_DOCUMENT_CHARS + 10);
		final AiKbAnswerRequest request = new AiKbAnswerRequest("질문입니다",
			List.of(new AiKbDocument(1L, "긴 문서", longContent)));

		final JsonNode document = parse(builder.userPrompt(request)).get("documents").get(0);

		assertThat(document.get("content").asString()).hasSize(KbPromptBuilder.MAX_DOCUMENT_CHARS);
		assertThat(document.get("truncated").asBoolean()).isTrue();
	}

	@Test
	void rejectsRequestWithoutQuestionOrDocuments() {
		final List<AiKbDocument> documents = List.of(new AiKbDocument(1L, "제목", "본문"));

		assertThatThrownBy(() -> builder.userPrompt(null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> builder.userPrompt(new AiKbAnswerRequest("  ", documents)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> builder.userPrompt(new AiKbAnswerRequest("질문", List.of())))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> builder.userPrompt(new AiKbAnswerRequest("질문", null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private JsonNode parse(final String prompt) {
		assertThat(prompt).startsWith(KbPromptBuilder.USER_PROMPT_PREFIX);
		return jsonMapper.readTree(prompt.substring(KbPromptBuilder.USER_PROMPT_PREFIX.length()));
	}
}
