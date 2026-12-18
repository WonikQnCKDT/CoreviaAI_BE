package org.wonik.coreviaai_be.domain.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

class KnowledgeHubBrowseServiceTest {

	private KnowledgeHubRegistrationRepository registrationRepository;
	private KnowledgeHubBrowseService service;

	@BeforeEach
	void setUp() {
		registrationRepository = mock(KnowledgeHubRegistrationRepository.class);
		final UserRepository userRepository = mock(UserRepository.class);
		final User viewer = mock(User.class);
		when(viewer.isActive()).thenReturn(true);
		when(userRepository.findById(anyLong())).thenReturn(Optional.of(viewer));
		service = new KnowledgeHubBrowseService(registrationRepository, mock(NoteVersionRepository.class), userRepository);
	}

	@Test
	void 키워드는_본문에서_찾고_대소문자를_구분하지_않는다() {
		givenUnpaged(null,
			entry(3, "회의 정리", "Quartz 세정 공정 조건"),
			entry(2, "업무 가이드", "일반 절차"),
			entry(1, "QUARTZ 체크리스트", null));

		final CursorPage<KnowledgeHubEntryView> page = service.browse(1L, "quartz", new CursorPageRequest(null, 20));

		assertThat(ids(page)).containsExactly(3L, 1L);
		assertThat(page.hasNext()).isFalse();
	}

	@Test
	void 키워드가_없으면_DB에서_페이지만큼만_가져온다() {
		givenPage(null, 20, entry(2, "가", "나"), entry(1, "다", "라"));

		final CursorPage<KnowledgeHubEntryView> page = service.browse(1L, "  ", new CursorPageRequest(null, 20));

		assertThat(ids(page)).containsExactly(2L, 1L);
	}

	@Test
	void 키워드에_와일드카드_문자가_있어도_글자_그대로_찾는다() {
		givenUnpaged(null, entry(2, "100% 달성", "본문"), entry(1, "백여 항목", "본문"));

		final CursorPage<KnowledgeHubEntryView> page = service.browse(1L, "100%", new CursorPageRequest(null, 20));

		assertThat(ids(page)).containsExactly(2L);
	}

	@Test
	void 키워드_검색은_커서로_나눠_받아도_이어서_찾는다() {
		givenUnpaged(null, entry(5, "a", "x"), entry(4, "b", "x"), entry(3, "c", "x"), entry(2, "d", "y"), entry(1, "e", "x"));

		final CursorPage<KnowledgeHubEntryView> first = service.browse(1L, "x", new CursorPageRequest(null, 2));
		assertThat(ids(first)).containsExactly(5L, 4L);
		assertThat(first.hasNext()).isTrue();

		givenUnpaged(4L, entry(3, "c", "x"), entry(2, "d", "y"), entry(1, "e", "x"));
		final CursorPage<KnowledgeHubEntryView> second = service.browse(1L, "x", new CursorPageRequest(4L, 2));
		assertThat(ids(second)).containsExactly(3L, 1L);
		assertThat(second.hasNext()).isFalse();
	}

	@Test
	void 키워드_없는_목록은_커서_페이지로_다음_존재_여부를_판단한다() {
		givenPage(null, 2, entry(5, "a", "x"), entry(4, "b", "x"), entry(3, "c", "x"));

		final CursorPage<KnowledgeHubEntryView> first = service.browse(1L, null, new CursorPageRequest(null, 2));
		assertThat(ids(first)).containsExactly(5L, 4L);
		assertThat(first.hasNext()).isTrue();
		assertThat(first.nextCursor()).isNotNull();
	}

	@Test
	void 일치하는_항목이_없으면_빈_페이지를_돌려준다() {
		givenUnpaged(null, entry(1, "가", "나"));

		final CursorPage<KnowledgeHubEntryView> page = service.browse(1L, "없는말", new CursorPageRequest(null, 20));

		assertThat(page.items()).isEmpty();
		assertThat(page.hasNext()).isFalse();
	}

	private void givenUnpaged(final Long cursorId, final KnowledgeHubEntryView... entries) {
		when(registrationRepository.findPublishedEntries(cursorId, Pageable.unpaged())).thenReturn(List.of(entries));
	}

	private void givenPage(final Long cursorId, final int size, final KnowledgeHubEntryView... entries) {
		when(registrationRepository.findPublishedEntries(cursorId, PageRequest.of(0, size + 1)))
			.thenReturn(List.of(entries));
	}

	private static List<Long> ids(final CursorPage<KnowledgeHubEntryView> page) {
		return page.items().stream().map(KnowledgeHubEntryView::registrationId).toList();
	}

	private static KnowledgeHubEntryView entry(final long registrationId, final String title, final String content) {
		return new KnowledgeHubEntryView(registrationId, 100L + registrationId, 200L + registrationId, 1, title, content);
	}
}
