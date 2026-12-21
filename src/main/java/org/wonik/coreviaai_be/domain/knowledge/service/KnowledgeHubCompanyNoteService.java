package org.wonik.coreviaai_be.domain.knowledge.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeHubAdminPolicy;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 관리자가 직접 쓰는 회사 노트(FR-KB-05). 승인 절차 없이 바로 공개되며, 저장할 때마다 버전 스냅샷을 남긴다.
 * 쓰기는 지식 허브 관리자만, 읽기는 로그인한 사용자 모두 가능하다.
 */
@Service
@RequiredArgsConstructor
public class KnowledgeHubCompanyNoteService {

	private static final int MAX_TITLE_LENGTH = 200;

	private final NoteRepository noteRepository;
	private final NoteVersionRepository noteVersionRepository;
	private final KnowledgeHubAdminPolicy adminPolicy;

	@Transactional(readOnly = true)
	public List<VersionedNote> list() {
		return noteRepository.findPublishedNotes(NoteOwnerType.COMPANY);
	}

	/**
	 * 회사 노트 한 건을 읽는다(AI WBS 초안 근거 자료 등). 읽기는 로그인한 사용자 모두 가능해 권한은 따로 검사하지 않는다.
	 * 개인 노트이거나 없는 번호면 KNOWLEDGE_COMPANY_NOTE_NOT_FOUND라서 개인 노트가 이 경로로 읽히지 않는다.
	 */
	@Transactional(readOnly = true)
	public Note get(final Long noteId) {
		return noteRepository.findById(noteId)
			.filter(note -> !note.isPersonal())
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND));
	}

	@Transactional(readOnly = true)
	public boolean isReadOnlyFor(final Long userId) {
		return !adminPolicy.isKnowledgeHubAdmin(userId);
	}

	@Transactional
	public VersionedNote create(final Long adminId, final String title, final String content) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final String normalizedTitle = normalizeTitle(title);
		final Note note = noteRepository.save(Note.company(adminId, normalizedTitle, content));
		final NoteVersion version = noteVersionRepository.save(NoteVersion.of(note.getId(), 1, normalizedTitle, content));
		return VersionedNote.of(note, version);
	}

	@Transactional
	public VersionedNote update(final Long adminId, final Long noteId, final String title, final String content) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final Note note = findCompanyNote(noteId);
		if (title != null) {
			note.rename(normalizeTitle(title));
		}
		if (content != null) {
			note.changeContent(content);
		}
		final NoteVersion version = noteVersionRepository.save(
			NoteVersion.of(note.getId(), nextVersionNo(note.getId()), note.getTitle(), note.getContent()));
		return VersionedNote.of(note, version);
	}

	@Transactional
	public void delete(final Long adminId, final Long noteId) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final Note note = findCompanyNote(noteId);
		noteVersionRepository.deleteAllByNoteId(note.getId());
		noteRepository.delete(note);
	}

	private Note findCompanyNote(final Long noteId) {
		return noteRepository.findByIdAndOwnerTypeForUpdate(noteId, NoteOwnerType.COMPANY)
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND));
	}

	private int nextVersionNo(final Long noteId) {
		return noteVersionRepository.findTopByNoteIdOrderByVersionNoDesc(noteId)
			.map(latest -> latest.getVersionNo() + 1)
			.orElse(1);
	}

	private static String normalizeTitle(final String title) {
		final String trimmed = title == null ? "" : title.trim();
		if (trimmed.isEmpty() || trimmed.length() > MAX_TITLE_LENGTH) {
			throw new CustomException(ErrorCode.NOTE_TITLE_REQUIRED);
		}
		return trimmed;
	}
}
