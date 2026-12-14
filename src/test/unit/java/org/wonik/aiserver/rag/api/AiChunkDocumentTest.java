package org.wonik.aiserver.rag.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiChunkDocumentTest {

	@Test
	@DisplayName("본문이 비어 있어도 만들 수 있다(기존 조각만 지우는 용도)")
	void blankContentIsAllowed() {
		final AiChunkDocument document = new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "", "KB");

		assertThat(document.content()).isEmpty();
	}

	@Test
	@DisplayName("공개 범위는 200자까지 받는다")
	void visibilityScopeUpToMaxLength() {
		final String scope = "a".repeat(AiChunkDocument.MAX_VISIBILITY_SCOPE_LENGTH);

		assertThat(new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "본문", scope).visibilityScope())
			.hasSize(200);
	}

	@Test
	@DisplayName("글 종류나 원본 ID가 없으면 거부한다")
	void rejectsMissingSource() {
		assertThatThrownBy(() -> new AiChunkDocument(null, 1L, "제목", "본문", "KB"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AiChunkDocument(AiChunkSourceType.KB, null, "제목", "본문", "KB"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("공개 범위가 비었거나 없으면 거부한다")
	void rejectsBlankVisibilityScope() {
		assertThatThrownBy(() -> new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "본문", " "))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "본문", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("공개 범위가 200자를 넘으면 거부한다")
	void rejectsTooLongVisibilityScope() {
		final String scope = "a".repeat(AiChunkDocument.MAX_VISIBILITY_SCOPE_LENGTH + 1);

		assertThatThrownBy(() -> new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "본문", scope))
			.isInstanceOf(IllegalArgumentException.class);
	}
}

