package org.wonik.coreviaai_be.domain.feature.note.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOperation;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeMarkdownCleaner;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;

class NoteIndexingHandlerTest {

	private final NoteRepository noteRepository = mock(NoteRepository.class);
	private final NoteFolderRepository folderRepository = mock(NoteFolderRepository.class);
	private final DocumentChunkIndex chunkIndex = mock(DocumentChunkIndex.class);
	private final NoteIndexingHandler handler = new NoteIndexingHandler(
		noteRepository, folderRepository, new KnowledgeMarkdownCleaner(), chunkIndex);

	@Test
	@DisplayName("개인 노트는 이미지 표시를 빼고 소유자 범위로 색인한다")
	void indexesPersonalNoteForOwner() {
		when(noteRepository.findById(3L)).thenReturn(Optional.of(
			Note.of(8L, null, "회의 메모", "월요일 회의\n\n![도식](data:image/png;base64,aaaa)")));

		handler.apply(3L, IndexingOperation.UPSERT);

		final ArgumentCaptor<AiChunkDocument> captor = ArgumentCaptor.forClass(AiChunkDocument.class);
		verify(chunkIndex).index(captor.capture());
		final AiChunkDocument document = captor.getValue();
		assertThat(document.sourceType()).isEqualTo(AiChunkSourceType.NOTE);
		assertThat(document.sourceId()).isEqualTo(3L);
		assertThat(document.title()).isEqualTo("회의 메모");
		assertThat(document.content()).isEqualTo("월요일 회의");
		assertThat(document.visibilityScope()).isEqualTo("USER:8");
		verify(chunkIndex, never()).remove(AiChunkSourceType.NOTE, 3L);
	}

	@Test
	@DisplayName("개인 폴더의 노트도 색인한다")
	void indexesNoteInPersonalFolder() {
		when(noteRepository.findById(4L)).thenReturn(Optional.of(Note.of(8L, 11L, "수신함", "본문")));
		when(folderRepository.findById(11L)).thenReturn(Optional.of(NoteFolder.of(8L, null, "수신함", 0, true)));

		handler.apply(4L, IndexingOperation.UPSERT);

		verify(chunkIndex).index(org.mockito.ArgumentMatchers.any());
	}

	@Test
	@DisplayName("삭제 요청은 조각을 지운다")
	void removesOnDelete() {
		handler.apply(3L, IndexingOperation.DELETE);

		verify(chunkIndex).remove(AiChunkSourceType.NOTE, 3L);
		verify(chunkIndex, never()).index(org.mockito.ArgumentMatchers.any());
	}

	@Test
	@DisplayName("노트가 없으면 남아 있는 조각을 지운다")
	void removesWhenNoteIsGone() {
		when(noteRepository.findById(3L)).thenReturn(Optional.empty());

		handler.apply(3L, IndexingOperation.UPSERT);

		verify(chunkIndex).remove(AiChunkSourceType.NOTE, 3L);
		verify(chunkIndex, never()).index(org.mockito.ArgumentMatchers.any());
	}

	@Test
	@DisplayName("프로젝트 폴더 노트와 회사 노트는 색인하지 않고 기존 조각을 지운다")
	void removesProjectAndCompanyNotes() {
		when(noteRepository.findById(5L)).thenReturn(Optional.of(Note.of(8L, 20L, "프로젝트", "본문")));
		when(folderRepository.findById(20L)).thenReturn(Optional.of(
			NoteFolder.project(8L, 70L, null, "프로젝트 노트", 0, true)));
		when(noteRepository.findById(6L)).thenReturn(Optional.of(Note.company(8L, "회사", "규정")));

		handler.apply(5L, IndexingOperation.UPSERT);
		handler.apply(6L, IndexingOperation.UPSERT);

		verify(chunkIndex).remove(AiChunkSourceType.NOTE, 5L);
		verify(chunkIndex).remove(AiChunkSourceType.NOTE, 6L);
		verify(chunkIndex, never()).index(org.mockito.ArgumentMatchers.any());
	}
}
