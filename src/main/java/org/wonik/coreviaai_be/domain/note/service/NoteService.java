package org.wonik.coreviaai_be.domain.note.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteLinkTargetType;
import org.wonik.coreviaai_be.domain.note.repository.NoteLinkRepository;
import org.wonik.coreviaai_be.domain.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.note.service.result.NoteExportResult;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.schedule.repository.PersonalEventRepository;
import org.wonik.coreviaai_be.domain.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 개인 노트 폴더·노트(FR-PSN-05). 모든 작업은 본인 소유 데이터로 제한하고,
 * 남의 폴더·노트는 존재 여부를 드러내지 않도록 404로 응답한다.
 */
@Service
@RequiredArgsConstructor
public class NoteService {

	static final String INBOX_NAME = "수신함";
	private static final int MAX_NAME_LENGTH = 100;

	private final NoteFolderRepository folderRepository;
	private final NoteRepository noteRepository;
	private final NoteLinkRepository noteLinkRepository;
	private final PersonalEventRepository personalEventRepository;
	private final WbsTaskRepository wbsTaskRepository;
	private final MilestoneRepository milestoneRepository;
	private final ProjectAccessPolicy accessPolicy;
	private final Clock clock;

	/** 폴더 목록. 기본 폴더(수신함)가 없으면 이때 만든다. */
	@Transactional
	public List<NoteFolder> listFolders(final Long userId) {
		ensureInbox(userId);
		return folderRepository.findAllByUserIdOrderBySortOrderAscIdAsc(userId);
	}

	@Transactional
	public NoteFolder createFolder(final Long userId, final Long parentId, final String name) {
		if (parentId != null) {
			requireFolder(userId, parentId);
		}
		final int sortOrder = (int) folderRepository.countByUserIdAndParentId(userId, parentId);
		return folderRepository.save(NoteFolder.of(userId, parentId, normalizeFolderName(name), sortOrder, false));
	}

	@Transactional
	public NoteFolder renameFolder(final Long userId, final Long folderId, final String name) {
		final NoteFolder folder = requireFolder(userId, folderId);
		folder.rename(normalizeFolderName(name));
		return folder;
	}

	@Transactional
	public void deleteFolder(final Long userId, final Long folderId) {
		final NoteFolder folder = requireFolder(userId, folderId);
		if (folder.isDefaultFolder()) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_DEFAULT_DELETE_FORBIDDEN);
		}
		if (folderRepository.countByUserIdAndParentId(userId, folderId) > 0
			|| noteRepository.countByUserIdAndFolderId(userId, folderId) > 0) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_NOT_EMPTY);
		}
		folderRepository.delete(folder);
	}

	@Transactional(readOnly = true)
	public CursorPage<Note> listNotes(final Long userId, final Long folderId, final CursorPageRequest page) {
		if (folderId != null) {
			requireFolder(userId, folderId);
		}
		return CursorPage.of(
			noteRepository.findPage(userId, folderId, page.cursorId(), page.fetchPageable()),
			page.size(),
			Note::getId
		);
	}

	/** 노트 생성. 폴더를 지정하지 않으면 수신함에 둔다. */
	@Transactional
	public Note createNote(final Long userId, final Long folderId, final String title, final String content) {
		final Long targetFolderId = folderId == null
			? ensureInbox(userId).getId()
			: requireFolder(userId, folderId).getId();
		return noteRepository.save(Note.of(userId, targetFolderId, normalizeTitle(title), content));
	}

	@Transactional(readOnly = true)
	public Note getNote(final Long userId, final Long noteId) {
		return requireNote(userId, noteId);
	}

	/** 노트 수정. null인 항목은 바꾸지 않는다(본문을 비우려면 빈 문자열을 보낸다). */
	@Transactional
	public Note updateNote(final Long userId, final Long noteId, final String title, final String content,
		final Long folderId) {
		final Note note = requireNote(userId, noteId);
		if (title != null) {
			note.rename(normalizeTitle(title));
		}
		if (content != null) {
			note.changeContent(content);
		}
		if (folderId != null) {
			note.moveTo(requireFolder(userId, folderId).getId());
		}
		return note;
	}

	@Transactional
	public void deleteNote(final Long userId, final Long noteId) {
		final Note note = requireNote(userId, noteId);
		noteLinkRepository.deleteAll(noteLinkRepository.findAllByNoteIdOrderByIdAsc(noteId));
		noteRepository.delete(note);
	}

	@Transactional(readOnly = true)
	public List<NoteLink> listLinks(final Long userId, final Long noteId) {
		requireNote(userId, noteId);
		return noteLinkRepository.findAllByNoteIdOrderByIdAsc(noteId);
	}

	/** 노트에 업무·개인 일정·마일스톤을 연결한다. 본인 일정이거나 볼 수 있는 프로젝트의 항목만 허용한다. */
	@Transactional
	public NoteLink addLink(final Long userId, final Long noteId, final NoteLinkTargetType targetType,
		final Long targetId) {
		requireNote(userId, noteId);
		if (noteLinkRepository.existsByNoteIdAndTargetTypeAndTargetId(noteId, targetType, targetId)) {
			throw new CustomException(ErrorCode.NOTE_LINK_DUPLICATED);
		}
		requireLinkableTarget(userId, targetType, targetId);
		try {
			return noteLinkRepository.saveAndFlush(NoteLink.of(noteId, targetType, targetId, Instant.now(clock)));
		} catch (final DataIntegrityViolationException e) {
			throw new CustomException(ErrorCode.NOTE_LINK_DUPLICATED, e);
		}
	}

	@Transactional
	public void removeLink(final Long userId, final Long noteId, final Long linkId) {
		requireNote(userId, noteId);
		final NoteLink link = noteLinkRepository.findByIdAndNoteId(linkId, noteId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_LINK_NOT_FOUND));
		noteLinkRepository.delete(link);
	}

	/** 대상이 없거나 볼 수 없으면 같은 404로 응답해 존재 여부를 드러내지 않는다. */
	private void requireLinkableTarget(final Long userId, final NoteLinkTargetType targetType, final Long targetId) {
		if (targetType == NoteLinkTargetType.PERSONAL_EVENT) {
			personalEventRepository.findByIdAndUserId(targetId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.NOTE_LINK_TARGET_NOT_FOUND));
			return;
		}
		final Long projectId;
		if (targetType == NoteLinkTargetType.TASK) {
			projectId = wbsTaskRepository.findById(targetId).map(WbsTask::getProjectId)
				.orElseThrow(() -> new CustomException(ErrorCode.NOTE_LINK_TARGET_NOT_FOUND));
		} else {
			projectId = milestoneRepository.findById(targetId).map(Milestone::getProjectId)
				.orElseThrow(() -> new CustomException(ErrorCode.NOTE_LINK_TARGET_NOT_FOUND));
		}
		try {
			accessPolicy.getVisibleProject(userId, projectId);
		} catch (CustomException e) {
			throw new CustomException(ErrorCode.NOTE_LINK_TARGET_NOT_FOUND);
		}
	}

	/** 노트를 Markdown 파일로 내보낸다. 제목을 첫 줄 제목으로 두고 본문을 이어 붙인다. */
	@Transactional(readOnly = true)
	public NoteExportResult exportMarkdown(final Long userId, final Long noteId) {
		final Note note = requireNote(userId, noteId);
		final String body = note.getContent() == null ? "" : note.getContent();
		return new NoteExportResult(note.getTitle() + ".md", "# " + note.getTitle() + "\n\n" + body + "\n");
	}

	private NoteFolder ensureInbox(final Long userId) {
		return folderRepository.findFirstByUserIdAndDefaultFolderTrue(userId)
			.orElseGet(() -> folderRepository.save(NoteFolder.of(userId, null, INBOX_NAME, 0, true)));
	}

	private NoteFolder requireFolder(final Long userId, final Long folderId) {
		return folderRepository.findByIdAndUserId(folderId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
	}

	private Note requireNote(final Long userId, final Long noteId) {
		return noteRepository.findByIdAndUserId(noteId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
	}

	private static String normalizeTitle(final String title) {
		final String normalized = title == null ? "" : title.strip();
		if (normalized.isEmpty()) {
			throw new CustomException(ErrorCode.NOTE_TITLE_REQUIRED);
		}
		return normalized;
	}

	private static String normalizeFolderName(final String name) {
		final String normalized = name == null ? "" : name.strip();
		if (normalized.isEmpty() || normalized.length() > MAX_NAME_LENGTH) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_NAME_REQUIRED);
		}
		return normalized;
	}
}
