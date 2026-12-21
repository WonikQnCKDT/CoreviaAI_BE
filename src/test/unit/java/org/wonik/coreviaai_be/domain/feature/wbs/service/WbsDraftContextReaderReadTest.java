package org.wonik.coreviaai_be.domain.feature.wbs.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsDraftAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftNote;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.WbsDraftContext;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.repository.UserRepository;

class WbsDraftContextReaderReadTest {

	private static final Long USER_ID = 1L;
	private static final Long PROJECT_ID = 10L;

	private NoteService noteService;
	private KnowledgeHubBrowseService knowledgeBrowseService;
	private KnowledgeHubCompanyNoteService companyNoteService;
	private WbsDraftContextReader reader;

	@BeforeEach
	void setUp() {
		final WbsDraftAccessPolicy accessPolicy = mock(WbsDraftAccessPolicy.class);
		final Project project = mock(Project.class);
		when(project.getId()).thenReturn(PROJECT_ID);
		when(project.getName()).thenReturn("구매 시스템");
		when(accessPolicy.getDraftableProject(USER_ID, PROJECT_ID)).thenReturn(project);

		noteService = mock(NoteService.class);
		knowledgeBrowseService = mock(KnowledgeHubBrowseService.class);
		companyNoteService = mock(KnowledgeHubCompanyNoteService.class);
		reader = new WbsDraftContextReader(accessPolicy, mock(ProjectPhaseRepository.class),
			mock(ProjectMemberRepository.class), mock(UserRepository.class), mock(WbsTaskRepository.class),
			noteService, knowledgeBrowseService, companyNoteService);
	}

	@Test
	@DisplayName("지식 허브 공개 문서를 읽어 첨부 노트 뒤에 담는다")
	void appendsKnowledgeAfterNotes() {
		stubNote(5L, "회의 노트", "노트 본문");
		when(knowledgeBrowseService.getPublished(USER_ID, 100L))
			.thenReturn(new KnowledgeHubEntryView(100L, 7L, 200L, 1, "WBS 매뉴얼", "매뉴얼 본문"));

		final WbsDraftContext context = reader.read(USER_ID, PROJECT_ID, command(List.of(5L), List.of(100L)));

		assertThat(context.notes()).extracting(DraftNote::title).containsExactly("회의 노트", "WBS 매뉴얼");
		assertThat(context.notes().get(1).noteId()).isEqualTo(7L);
		verify(knowledgeBrowseService).getPublished(USER_ID, 100L);
	}

	@Test
	@DisplayName("이미 노트로 첨부한 원본과 같은 지식 허브 문서는 한 번만 담는다")
	void skipsKnowledgeWhenSameNoteAlreadyAttached() {
		stubNote(7L, "WBS 매뉴얼", "노트 본문");
		when(knowledgeBrowseService.getPublished(USER_ID, 100L))
			.thenReturn(new KnowledgeHubEntryView(100L, 7L, 200L, 1, "WBS 매뉴얼", "매뉴얼 본문"));

		final WbsDraftContext context = reader.read(USER_ID, PROJECT_ID, command(List.of(7L), List.of(100L)));

		assertThat(context.notes()).hasSize(1);
		assertThat(context.notes().get(0).content()).isEqualTo("노트 본문");
	}

	@Test
	@DisplayName("지식 허브 문서 번호가 없으면 지식 허브 서비스를 부르지 않는다")
	void noKnowledgeIdsDoesNotCallKnowledgeService() {
		stubNote(5L, "회의 노트", "노트 본문");

		final WbsDraftContext context = reader.read(USER_ID, PROJECT_ID, command(List.of(5L), List.of()));

		assertThat(context.notes()).hasSize(1);
		verify(knowledgeBrowseService, never()).getPublished(anyLong(), anyLong());
	}

	@Test
	@DisplayName("전사 공용 문서는 노트와 지식 허브 문서 뒤에 담는다")
	void appendsCompanyNotesAfterNotesAndKnowledge() {
		stubNote(5L, "회의 노트", "노트 본문");
		when(knowledgeBrowseService.getPublished(USER_ID, 100L))
			.thenReturn(new KnowledgeHubEntryView(100L, 7L, 200L, 1, "WBS 매뉴얼", "매뉴얼 본문"));
		when(companyNoteService.get(300L)).thenReturn(Note.company(9L, "전사 WBS 작성 기준", "전사 본문"));

		final WbsDraftContext context = reader.read(USER_ID, PROJECT_ID,
			command(List.of(5L), List.of(100L), List.of(300L)));

		assertThat(context.notes()).extracting(DraftNote::title)
			.containsExactly("회의 노트", "WBS 매뉴얼", "전사 WBS 작성 기준");
		assertThat(context.notes().get(2).content()).isEqualTo("전사 본문");
		verify(companyNoteService).get(300L);
	}

	@Test
	@DisplayName("전사 공용 문서 번호가 없으면 전사 공용 문서 서비스를 부르지 않는다")
	void noCompanyIdsDoesNotCallCompanyService() {
		stubNote(5L, "회의 노트", "노트 본문");

		final WbsDraftContext context = reader.read(USER_ID, PROJECT_ID, command(List.of(5L), List.of()));

		assertThat(context.notes()).hasSize(1);
		verify(companyNoteService, never()).get(anyLong());
	}

	@Test
	@DisplayName("전사 공용 문서를 읽지 못하면 오류를 그대로 올린다")
	void companyNoteNotFoundPropagates() {
		when(companyNoteService.get(999L))
			.thenThrow(new CustomException(ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND));

		assertThatThrownBy(() -> reader.read(USER_ID, PROJECT_ID, command(List.of(), List.of(), List.of(999L))))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND);
	}

	/** 노트 번호는 DB가 정하므로 목에서는 따로 지정하지 않는다. 제목과 본문으로 구분한다. */
	private void stubNote(final Long noteId, final String title, final String content) {
		final NoteView view = mock(NoteView.class);
		when(view.note()).thenReturn(Note.of(USER_ID, null, title, content));
		when(noteService.getNote(USER_ID, noteId)).thenReturn(view);
	}

	private static GenerateWbsDraftCommand command(final List<Long> noteIds, final List<Long> knowledgeIds) {
		return command(noteIds, knowledgeIds, List.of());
	}

	private static GenerateWbsDraftCommand command(final List<Long> noteIds, final List<Long> knowledgeIds,
		final List<Long> companyNoteIds) {
		return new GenerateWbsDraftCommand(null, "발주 등록", List.of(), null, noteIds, knowledgeIds, companyNoteIds);
	}
}
