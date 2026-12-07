package org.wonik.coreviaai_be.domain.kb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.kb.policy.KbKeywordExtractor;
import org.wonik.coreviaai_be.domain.kb.service.result.KbEvidence;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

class KbEvidenceFinderTest {

	private static final Long VIEWER_ID = 7L;

	private final KnowledgeHubBrowseService browseService = mock(KnowledgeHubBrowseService.class);
	private final KbEvidenceFinder finder = new KbEvidenceFinder(new KbKeywordExtractor(), browseService);

	@Test
	void putsDocumentsMatchingMoreKeywordsFirst() {
		stubBrowse("배포", entry(1L), entry(2L));
		stubBrowse("일정", entry(2L), entry(3L));

		final List<KbEvidence> result = finder.find(VIEWER_ID, "배포 일정은 언제야?");

		assertThat(result).extracting(KbEvidence::registrationId).containsExactly(2L, 3L, 1L);
		assertThat(result.get(0).matchedKeywords()).isEqualTo(2);
	}

	@Test
	void returnsAtMostFiveAndNewestFirstWhenCountsAreEqual() {
		stubBrowse("배포", entry(1L), entry(2L), entry(3L), entry(4L), entry(5L), entry(6L), entry(7L));

		assertThat(finder.find(VIEWER_ID, "배포")).extracting(KbEvidence::registrationId)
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

	private void stubBrowse(final String keyword, final KnowledgeHubEntryView... entries) {
		when(browseService.browse(eq(VIEWER_ID), eq(keyword), any(CursorPageRequest.class)))
			.thenReturn(new CursorPage<>(List.of(entries), null, false));
	}

	private static KnowledgeHubEntryView entry(final long registrationId) {
		return new KnowledgeHubEntryView(registrationId, registrationId + 100, registrationId + 1000, 1,
			"제목" + registrationId, "본문" + registrationId);
	}
}
