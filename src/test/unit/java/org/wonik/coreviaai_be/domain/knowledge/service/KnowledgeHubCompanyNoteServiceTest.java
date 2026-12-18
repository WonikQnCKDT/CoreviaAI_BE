package org.wonik.coreviaai_be.domain.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeHubAdminPolicy;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.global.common.exception.CustomException;

@ExtendWith(MockitoExtension.class)
class KnowledgeHubCompanyNoteServiceTest {

	@Mock private NoteRepository notes;
	@Mock private NoteVersionRepository versions;
	@Mock private KnowledgeHubAdminPolicy adminPolicy;
	@InjectMocks private KnowledgeHubCompanyNoteService service;
	@Captor private ArgumentCaptor<NoteVersion> snapshot;

	@Test
	void firstPublicationStoresTheNormalizedTitleAndFullMarkdownAsVersionOne() {
		when(notes.save(any(Note.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(versions.save(snapshot.capture())).thenAnswer(invocation -> invocation.getArgument(0));
		final String title = "가".repeat(200);

		final var published = service.create(1L, " " + title + " ", "# 공지\n\n- 일정 확인");

		assertThat(published.versionNo()).isEqualTo(1);
		assertThat(snapshot.getValue().getTitle()).isEqualTo(title);
		assertThat(snapshot.getValue().getContent()).isEqualTo("# 공지\n\n- 일정 확인");
	}

	@Test
	void blankAndOverLimitTitlesDoNotCreateAPublicNote() {
		assertThatThrownBy(() -> service.create(1L, " ", "본문")).isInstanceOf(CustomException.class);
		assertThatThrownBy(() -> service.create(1L, "가".repeat(201), "본문")).isInstanceOf(CustomException.class);
		verifyNoInteractions(notes, versions);
	}
}
