package org.wonik.coreviaai_be.domain.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeKeywordExtractor;

class KnowledgeHubCompanyNoteFinderTest {

	private final KnowledgeHubCompanyNoteService companyNoteService = mock(KnowledgeHubCompanyNoteService.class);
	private final KnowledgeHubCompanyNoteFinder finder = new KnowledgeHubCompanyNoteFinder(companyNoteService, new KnowledgeKeywordExtractor());

	@Test
	@DisplayName("제목으로 찾고, 흔한 단어 하나만 걸린 문서는 빼며, 대소문자를 가리지 않는다")
	void findsByTitle() {
		returns(note(1L, "네이버 오픈 API 종류", "검색, 지도"), note(2L, "신입사원 교육 규정", "교육 종류는 두 가지다"));

		assertThat(find("네이버 오픈 api 종류")).containsExactly(1L);
	}

	@Test
	@DisplayName("띄어쓰기가 달라도 찾고, 본문에만 있는 말로도 찾는다")
	void ignoresSpacesAndSearchesContent() {
		returns(note(1L, "신입 사원 교육 규정", "온보딩은 2주 동안 진행한다"), note(2L, "WBS 작성 기준", null));

		assertThat(find("신입사원 교육")).containsExactly(1L);
		assertThat(find("온보딩")).containsExactly(1L);
	}

	@Test
	@DisplayName("제목에 많이 걸린 문서가 먼저이고, 같으면 최근 문서가 먼저이며, 최대 3건이다")
	void ordersAndLimits() {
		returns(note(5L, "기타", "보안 규정"), note(4L, "보안", "규정"), note(3L, "보안 규정", ""),
			note(2L, "보안 규정", ""), note(1L, "기타", "보안 규정"));

		assertThat(find("보안 규정")).containsExactly(3L, 2L, 4L);
	}

	@Test
	@DisplayName("핵심 단어가 없으면 조회하지 않고, 걸린 문서가 없으면 빈 목록이다")
	void returnsEmpty() {
		assertThat(finder.find("뭐 있어?")).isEmpty();
		verifyNoInteractions(companyNoteService);
		returns(note(1L, "신입사원 교육 규정", "본문"));

		assertThat(find("출장비 정산")).isEmpty();
	}

	private List<Long> find(final String question) {
		return finder.find(question).stream().map(found -> found.note().getId()).toList();
	}

	private void returns(final VersionedNote... notes) {
		when(companyNoteService.list()).thenReturn(List.of(notes));
	}

	private static VersionedNote note(final Long id, final String title, final String content) {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(id);
		when(note.getTitle()).thenReturn(title);
		when(note.getContent()).thenReturn(content);
		return new VersionedNote(note, id, 1);
	}
}
