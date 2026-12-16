package org.wonik.coreviaai_be.domain.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeKeywordExtractor;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

class KnowledgeEvidenceFinderTest {

	private static final Long VIEWER_ID = 7L;

	private final KnowledgeHubBrowseService browseService = mock(KnowledgeHubBrowseService.class);
	private final FakeChunkIndex chunkIndex = new FakeChunkIndex();
	private final KnowledgeEvidenceFinder finder = new KnowledgeEvidenceFinder(new KnowledgeKeywordExtractor(), browseService, chunkIndex);

	@Test
	void putsDocumentsMatchingMoreKeywordsFirst() {
		stubBrowse("배포", entry(1L), entry(2L));
		stubBrowse("일정", entry(2L), entry(3L));

		final List<KnowledgeEvidence> result = finder.find(VIEWER_ID, "배포 일정은 언제야?");

		assertThat(result).extracting(KnowledgeEvidence::registrationId).containsExactly(2L, 3L, 1L);
		assertThat(result.get(0).matchedKeywords()).isEqualTo(2);
	}

	@Test
	void returnsAtMostFiveAndNewestFirstWhenCountsAreEqual() {
		stubBrowse("배포", entry(1L), entry(2L), entry(3L), entry(4L), entry(5L), entry(6L), entry(7L));

		assertThat(finder.find(VIEWER_ID, "배포")).extracting(KnowledgeEvidence::registrationId)
			.containsExactly(7L, 6L, 5L, 4L, 3L);
	}

	@Test
	void doesNotSearchWhenQuestionHasNoKeywords() {
		assertThat(finder.find(VIEWER_ID, "뭐?")).isEmpty();

		verify(browseService, never()).browse(any(), any(), any());
	}

	@Test
	void searchesAsTheViewerSoHubPermissionRulesApply() {
		stubBrowse("배포");

		assertThat(finder.find(VIEWER_ID, "배포")).isEmpty();

		verify(browseService).browse(eq(VIEWER_ID), eq("배포"), any(CursorPageRequest.class));
	}

	@Test
	@DisplayName("의미 검색 결과는 비슷한 순서대로 쓰되, 질문자 권한·공개 확인을 통과한 KB 문서만 근거로 쓴다")
	void usesSemanticHitsThatPassHubCheck() {
		chunkIndex.available = true;
		chunkIndex.hits = List.of(
			hit(AiChunkSourceType.KB, 3L, 0.9),
			hit(AiChunkSourceType.KB, 1L, 0.8),
			hit(AiChunkSourceType.GLOSSARY, 9L, 0.7),
			hit(AiChunkSourceType.KB, 2L, 0.6));
		stubPublished();
		when(browseService.getPublished(VIEWER_ID, 1L))
			.thenThrow(new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));

		final List<KnowledgeEvidence> result = finder.find(VIEWER_ID, "배포 일정은 언제야?");

		assertThat(result).extracting(KnowledgeEvidence::registrationId).containsExactly(3L, 2L);
		assertThat(result).extracting(KnowledgeEvidence::matchedKeywords).containsOnly(0);
		assertThat(chunkIndex.queries).containsExactly("배포 일정은 언제야?");
		verify(browseService, never()).browse(any(), any(), any());
	}

	@Test
	@DisplayName("의미 검색 후보가 많아도 근거는 최대 다섯 건이다")
	void semanticReturnsAtMostFive() {
		chunkIndex.available = true;
		final List<AiChunkHit> hits = new ArrayList<>();
		for (long id = 1; id <= 8; id++) {
			hits.add(hit(AiChunkSourceType.KB, id, 1.0 - id / 10.0));
		}
		chunkIndex.hits = hits;
		stubPublished();

		assertThat(finder.find(VIEWER_ID, "배포")).extracting(KnowledgeEvidence::registrationId)
			.containsExactly(1L, 2L, 3L, 4L, 5L);
	}

	@Test
	@DisplayName("의미 검색 결과가 없으면 키워드 검색으로 찾는다")
	void fallsBackToKeywordsWhenNoSemanticHits() {
		chunkIndex.available = true;
		stubBrowse("배포", entry(4L));

		assertThat(finder.find(VIEWER_ID, "배포")).extracting(KnowledgeEvidence::registrationId).containsExactly(4L);
	}

	@Test
	@DisplayName("의미 검색이 실패하면 키워드 검색으로 찾는다")
	void fallsBackToKeywordsWhenSemanticSearchFails() {
		chunkIndex.available = true;
		chunkIndex.failure = new CustomException(ErrorCode.AI_TIMEOUT);
		stubBrowse("배포", entry(4L));

		assertThat(finder.find(VIEWER_ID, "배포")).extracting(KnowledgeEvidence::registrationId).containsExactly(4L);
	}

	@Test
	@DisplayName("질문자 확인 오류는 숨기지 않고 그대로 알린다")
	void propagatesViewerErrors() {
		chunkIndex.available = true;
		chunkIndex.hits = List.of(hit(AiChunkSourceType.KB, 3L, 0.9));
		when(browseService.getPublished(VIEWER_ID, 3L)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));

		assertThatThrownBy(() -> finder.find(VIEWER_ID, "배포"))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	private void stubBrowse(final String keyword, final KnowledgeHubEntryView... entries) {
		when(browseService.browse(eq(VIEWER_ID), eq(keyword), any(CursorPageRequest.class)))
			.thenReturn(new CursorPage<>(List.of(entries), null, false));
	}

	private void stubPublished() {
		when(browseService.getPublished(eq(VIEWER_ID), anyLong()))
			.thenAnswer(invocation -> entry(invocation.getArgument(1, Long.class)));
	}

	private static KnowledgeHubEntryView entry(final long registrationId) {
		return new KnowledgeHubEntryView(registrationId, registrationId + 100, registrationId + 1000, 1,
			"제목" + registrationId, "본문" + registrationId);
	}

	private static AiChunkHit hit(final AiChunkSourceType sourceType, final long sourceId, final double score) {
		return new AiChunkHit(sourceType, sourceId, score);
	}

	/** 우리가 정한 색인 계약의 가짜 구현. 기본은 꺼져 있어 기존 키워드 검색 테스트가 그대로 돈다. */
	private static final class FakeChunkIndex implements DocumentChunkIndex {

		private boolean available;
		private List<AiChunkHit> hits = List.of();
		private RuntimeException failure;
		private final List<String> queries = new ArrayList<>();

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public void index(final AiChunkDocument document) {
		}

		@Override
		public void remove(final AiChunkSourceType sourceType, final Long sourceId) {
		}

		@Override
		public List<AiChunkHit> search(final String query, final Set<AiChunkSourceType> sourceTypes, final int limit) {
			queries.add(query);
			if (failure != null) {
				throw failure;
			}
			return hits;
		}

		@Override
		public Map<Long, Instant> indexedSources(final AiChunkSourceType sourceType) {
			return Map.of();
		}
	}
}
