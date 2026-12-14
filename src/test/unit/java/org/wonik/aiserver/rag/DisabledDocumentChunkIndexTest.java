package org.wonik.aiserver.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class DisabledDocumentChunkIndexTest {

	private final DisabledDocumentChunkIndex index = new DisabledDocumentChunkIndex();

	@Test
	@DisplayName("꺼져 있으면 사용 불가라고 알려서 업무 모듈이 키워드 검색을 쓰게 한다")
	void isNotAvailable() {
		assertThat(index.isAvailable()).isFalse();
	}

	@Test
	@DisplayName("사용 불가인데 색인·삭제·검색·목록을 부르면 503(AI_NOT_READY)")
	void everyOperationIsNotReady() {
		assertNotReady(() -> index.index(new AiChunkDocument(AiChunkSourceType.KB, 1L, "제목", "본문", "KB")));
		assertNotReady(() -> index.remove(AiChunkSourceType.KB, 1L));
		assertNotReady(() -> index.search("질문", Set.of(AiChunkSourceType.KB), 5));
		assertNotReady(() -> index.indexedSources(AiChunkSourceType.KB));
	}

	private static void assertNotReady(final ThrowingCallable call) {
		assertThatThrownBy(call)
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.AI_NOT_READY);
	}
}

