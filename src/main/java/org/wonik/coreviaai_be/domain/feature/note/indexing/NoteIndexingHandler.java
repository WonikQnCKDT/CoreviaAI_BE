package org.wonik.coreviaai_be.domain.feature.note.indexing;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingOperation;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingSourceHandler;
import org.wonik.coreviaai_be.domain.ai.indexing.IndexingSourceKind;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeMarkdownCleaner;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;

/**
 * 개인 노트 색인. 챗봇 노트 검색과 같이, 소유자의 개인 노트만 넣는다.
 * 프로젝트 폴더에 있는 노트와 회사 노트는 빼고, 이미 들어가 있으면 지운다.
 * 조회 권한은 검색할 때 다시 확인한다. 여기서는 소유자 범위만 기록한다.
 */
@Component
public class NoteIndexingHandler implements IndexingSourceHandler {

	/** 소유자 한 명의 노트. 검색 쪽은 이 값만 믿지 않고 읽기 권한을 다시 본다. */
	static final String VISIBILITY_PREFIX = "USER:";

	private final NoteRepository noteRepository;
	private final NoteFolderRepository folderRepository;
	private final KnowledgeMarkdownCleaner markdownCleaner;
	private final DocumentChunkIndex chunkIndex;

	public NoteIndexingHandler(
		final NoteRepository noteRepository,
		final NoteFolderRepository folderRepository,
		final KnowledgeMarkdownCleaner markdownCleaner,
		final DocumentChunkIndex chunkIndex
	) {
		this.noteRepository = noteRepository;
		this.folderRepository = folderRepository;
		this.markdownCleaner = markdownCleaner;
		this.chunkIndex = chunkIndex;
	}

	@Override
	public IndexingSourceKind sourceKind() {
		return IndexingSourceKind.NOTE;
	}

	@Override
	public void apply(final long sourceId, final IndexingOperation operation) {
		if (operation == IndexingOperation.DELETE) {
			chunkIndex.remove(AiChunkSourceType.NOTE, sourceId);
			return;
		}
		final Note note = noteRepository.findById(sourceId).orElse(null);
		if (note == null || !indexable(note)) {
			chunkIndex.remove(AiChunkSourceType.NOTE, sourceId);
			return;
		}
		chunkIndex.index(new AiChunkDocument(
			AiChunkSourceType.NOTE,
			sourceId,
			note.getTitle(),
			markdownCleaner.clean(note.getContent()),
			VISIBILITY_PREFIX + note.getUserId()));
	}

	private boolean indexable(final Note note) {
		if (!note.isPersonal()) {
			return false;
		}
		if (note.getFolderId() == null) {
			return true;
		}
		return folderRepository.findById(note.getFolderId())
			.filter(folder -> folder.getProjectId() == null)
			.isPresent();
	}
}
