package org.wonik.coreviaai_be.domain.feature.note.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubRegistrationService;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.indexing.NoteIndexPublisher;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteLinkRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteShareRepository;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteExportResult;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.personal.schedule.repository.PersonalEventRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.time.QueryRangePolicy;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;

import lombok.RequiredArgsConstructor;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteResult;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteFolderResult;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import java.util.UUID;

/**
 * 개인 노트 폴더·노트(FR-PSN-05). 읽기는 소유자와 공유받은 사람에게 열려 있고(NoteAccessPolicy),
 * 수정·삭제·내보내기·링크·공유 관리는 소유자만 한다.
 * 권한 없는 노트는 존재를 드러내지 않도록 404로 응답하고, 공유받은 사람이 쓰기를 시도한 경우만 403으로 응답한다.
 */
@Service
@RequiredArgsConstructor
public class NoteService {

	static final String INBOX_NAME = "수신함";
	private static final int MAX_NAME_LENGTH = 100;

	private final NoteFolderRepository folderRepository;
	private final NoteRepository noteRepository;
	private final NoteLinkRepository noteLinkRepository;
	private final NoteShareService shareService;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String NOTE_CREATE = "NOTE_CREATE";
	private static final String PROJECT_NOTE_CREATE = "PROJECT_NOTE_CREATE";
	private static final String NOTE_FOLDER_CREATE = "NOTE_FOLDER_CREATE";
	private final NoteShareRepository noteShareRepository;
	private final KnowledgeHubRegistrationService knowledgeHubRegistrationService;
	private final PersonalEventRepository personalEventRepository;
	private final WbsTaskRepository wbsTaskRepository;
	private final MilestoneRepository milestoneRepository;
	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final ProjectFeatureAssignmentRepository projectFeatureAssignmentRepository;
	private final ProjectNoteFolderInitializer projectNoteFolderInitializer;
	private final NoteAccessPolicy noteAccessPolicy;
	private final Clock clock;
	private final ProjectActivityRecorder activityRecorder;
	private final AuditLogger auditLogger;
	private final NoteIndexPublisher noteIndexPublisher;

	/** 프로젝트 폴더는 해당 프로젝트가 노트 기능을 켜고 현재 사용자가 볼 수 있을 때만 반환한다. */
	@Transactional
	public List<NoteFolder> listProjectFolders(final Long userId, final Long projectId) {
		final var project = accessPolicy.getVisibleProject(userId, projectId);
		if (!projectFeatureAssignmentRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.NOTE)) {
			return List.of();
		}
		projectNoteFolderInitializer.initialize(project);
		return folderRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId);
	}

	/** 프로젝트 구성원 중 NOTE_EDIT 권한이 있는 사용자만 프로젝트 폴더를 변경한다. */
	@Transactional
	public NoteFolder renameProjectFolder(final AuditActor actor, final Long projectId, final Long folderId,
		final String name) {
		requireProjectNoteFolderEditor(actor.userId(), projectId);
		final NoteFolder folder = requireProjectFolder(projectId, folderId);
		final String normalizedName = normalizeFolderName(name);
		final String previousName = folder.getName();
		if (previousName.equals(normalizedName)) {
			return folder;
		}
		folder.rename(normalizedName);
		auditLogger.record(actor, AuditAction.PROJECT_NOTE_FOLDER_RENAMED, AuditTargetType.NOTE_FOLDER, folderId,
			AuditChanges.create().value("projectId", projectId).change("name", previousName, normalizedName));
		activityRecorder.record(projectId);
		return folder;
	}

	/** 프로젝트 루트는 보호하고, 내용이 없는 하위 폴더만 삭제한다. */
	@Transactional
	public void deleteProjectFolder(final AuditActor actor, final Long projectId, final Long folderId) {
		requireProjectNoteFolderEditor(actor.userId(), projectId);
		final NoteFolder folder = requireProjectFolder(projectId, folderId);
		if (folder.getParentId() == null) {
			throw new CustomException(ErrorCode.PROJECT_NOTE_ROOT_FOLDER_DELETE_FORBIDDEN);
		}
		if (folderRepository.countByProjectIdAndParentId(projectId, folderId) > 0
			|| noteRepository.countByFolderId(folderId) > 0) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_NOT_EMPTY);
		}
		folderRepository.delete(folder);
		activityRecorder.record(projectId);
		auditLogger.record(actor, AuditAction.PROJECT_NOTE_FOLDER_DELETED, AuditTargetType.NOTE_FOLDER, folderId,
			AuditChanges.create().value("projectId", projectId).value("name", folder.getName()));
	}

	/** 프로젝트 기본 폴더에 생성해 개인 노트 폴더와 분리한다. */
	@Transactional
	public Note createProjectNote(final Long userId, final Long projectId, final Long folderId,
		final String title, final String content) {
		final NoteFolder folder = folderRepository.findByIdAndProjectId(folderId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
		final Note note = noteRepository.save(Note.of(userId, folder.getId(), normalizeTitle(title), content));
		noteIndexPublisher.enqueueUpsert(note.getId());
		activityRecorder.record(projectId);
		return note;
	}

	@Transactional(readOnly = true)
	public List<Note> listProjectNotes(final Long projectId) {
		return noteRepository.findProjectNotes(projectId);
	}
	/** 폴더 목록. 기본 폴더(수신함)가 없으면 이때 만든다. */
	@Transactional
	public List<NoteFolder> listFolders(final Long userId) {
		ensureInbox(userId);
		return folderRepository.findAllByUserIdAndProjectIdIsNullOrderBySortOrderAscIdAsc(userId);
	}

	@Transactional
	public NoteFolder createFolder(final Long userId, final Long parentId, final String name) {
		if (parentId != null) {
			requireFolder(userId, parentId);
		}
		final int sortOrder = (int) folderRepository.countByUserIdAndProjectIdIsNullAndParentId(userId, parentId);
		return folderRepository.save(NoteFolder.of(userId, parentId, normalizeFolderName(name), sortOrder, false));
	}

	/**
	 * 같은 requestId 재전송에는 최초 생성 결과를 돌려주고 노트를 다시 만들지 않는다. 같은 requestId에 다른 입력이면 409.
	 */
	@Transactional
	public NoteResult createPersonalNoteIdempotent(final Long userId, final UUID requestId, final Long folderId,
		final String title, final String content, final LocalDate calendarDate) {
		return createPersonalNoteIdempotent(userId, requestId, folderId, title, content, calendarDate, null);
	}

	@Transactional
	public NoteResult createPersonalNoteIdempotent(final Long userId, final UUID requestId, final Long folderId,
		final String title, final String content, final LocalDate calendarDate, final NoteTag tag) {
		final String hash = tag == null ? RequestFingerprint.of(folderId, title, content, calendarDate)
			: RequestFingerprint.of(folderId, title, content, calendarDate, tag.name());
		return idempotentRequests.execute(userId, NOTE_CREATE, requestId, hash, NoteResult.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> NoteResult.from(createNote(userId, folderId, title, content, tag == null ? java.util.Set.of() : java.util.Set.of(tag), calendarDate)));
	}

	/** 프로젝트 노트 생성과 공유를 한 멱등 단위로 묶는다. 재전송에 공유를 다시 만들지 않는다. */
	@Transactional
	public NoteResult createProjectNoteIdempotent(final AuditActor actor, final Long userId, final Long projectId,
		final UUID requestId, final Long folderId, final String title, final String content) {
		return createProjectNoteIdempotent(actor, userId, projectId, requestId, folderId, title, content, null);
	}

	@Transactional
	public NoteResult createProjectNoteIdempotent(final AuditActor actor, final Long userId, final Long projectId,
		final UUID requestId, final Long folderId, final String title, final String content, final NoteTag tag) {
		final String hash = tag == null ? RequestFingerprint.of(projectId, folderId, title, content)
			: RequestFingerprint.of(projectId, folderId, title, content, tag.name());
		return idempotentRequests.execute(userId, PROJECT_NOTE_CREATE, requestId, hash, NoteResult.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> {
			final Note note = createProjectNote(userId, projectId, folderId, title, content);
			if (tag != null) note.setTags(java.util.Set.of(tag));
			shareService.share(actor, userId, note.getId(), NoteShareType.PROJECT, projectId);
			return NoteResult.from(note);
		});
	}

	@Transactional
	public NoteFolderResult createFolderIdempotent(final Long userId, final UUID requestId, final Long parentId,
		final String name) {
		final String hash = RequestFingerprint.of(parentId, name);
		return idempotentRequests.execute(userId, NOTE_FOLDER_CREATE, requestId, hash, NoteFolderResult.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> NoteFolderResult.from(createFolder(userId, parentId, name)));
	}

	@Transactional
	public NoteFolder renameFolder(final Long userId, final Long folderId, final String name) {
		final NoteFolder folder = requireFolder(userId, folderId);
		folder.rename(normalizeFolderName(name));
		return folder;
	}

	/**
	 * 폴더를 다른 부모 아래로 옮긴다(parentId가 null이면 최상위). 기본 폴더는 옮길 수 없고,
	 * 자기 자신이나 자기 하위 폴더 아래로는 옮길 수 없다. 옮긴 폴더는 새 부모의 마지막 순서가 된다.
	 */
	@Transactional
	public NoteFolder moveFolder(final Long userId, final Long folderId, final Long parentId) {
		final NoteFolder folder = requireFolder(userId, folderId);
		if (folder.isDefaultFolder()) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_DEFAULT_MOVE_FORBIDDEN);
		}
		if (Objects.equals(folder.getParentId(), parentId)) {
			return folder;
		}
		requireNoCycle(userId, folderId, parentId);
		folder.moveTo(parentId, (int) folderRepository.countByUserIdAndProjectIdIsNullAndParentId(userId, parentId));
		return folder;
	}

	@Transactional
	public void deleteFolder(final Long userId, final Long folderId) {
		final NoteFolder folder = requireFolder(userId, folderId);
		if (folder.isDefaultFolder()) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_DEFAULT_DELETE_FORBIDDEN);
		}
		if (folderRepository.countByUserIdAndProjectIdIsNullAndParentId(userId, folderId) > 0
			|| noteRepository.countByUserIdAndFolderId(userId, folderId) > 0) {
			throw new CustomException(ErrorCode.NOTE_FOLDER_NOT_EMPTY);
		}
		folderRepository.delete(folder);
	}

	@Transactional(readOnly = true)
	public CursorPage<Note> listNotes(final Long userId, final Long folderId, final CursorPageRequest page) {
		return listNotes(userId, folderId, null, page);
	}

	@Transactional(readOnly = true)
	public CursorPage<Note> listNotes(final Long userId, final Long folderId, final NoteTag tag, final CursorPageRequest page) {
		if (folderId != null) {
			requireFolder(userId, folderId);
		}
		return CursorPage.of(
			tag == null ? noteRepository.findPage(userId, folderId, page.cursorId(), page.fetchPageable())
				: noteRepository.findPageByTag(userId, tag, page.cursorId(), page.fetchPageable()),
			page.size(),
			Note::getId
		);
	}

	@Transactional(readOnly = true)
	public List<Note> listCalendarNotes(final Long userId, final LocalDate from, final LocalDate to) {
		QueryRangePolicy.requireDateRange(from, to);
		return noteRepository.findCalendarNotes(userId, from, to);
	}

	/** 노트 생성. 폴더를 지정하지 않으면 수신함에 둔다. */
	@Transactional
	public Note createNote(final Long userId, final Long folderId, final String title, final String content) {
		return createNote(userId, folderId, title, content, java.util.Set.of());
	}

	@Transactional
	public Note createNote(final Long userId, final Long folderId, final String title, final String content,
		final java.util.Set<NoteTag> tags) {
		return createNote(userId, folderId, title, content, tags, null);
	}

	@Transactional
	public Note createNote(final Long userId, final Long folderId, final String title, final String content,
		final java.util.Set<NoteTag> tags, final LocalDate calendarDate) {
		final Long targetFolderId = folderId == null
			? ensureInbox(userId).getId()
			: requireFolder(userId, folderId).getId();
		final Note note = Note.of(userId, targetFolderId, normalizeTitle(title), content, tags);
		note.setCalendarDate(calendarDate);
		final Note saved = noteRepository.save(note);
		noteIndexPublisher.enqueueUpsert(saved.getId());
		return saved;
	}

	@Transactional
	public Long ensureWorklogFolder(final Long userId) {
		return folderRepository.findFirstByUserIdAndNameOrderByIdAsc(userId, "업무일지")
			.orElseGet(() -> folderRepository.save(NoteFolder.of(userId, null, "업무일지",
				(int) folderRepository.countByUserIdAndParentId(userId, null), false))).getId();
	}

	/** 노트 조회. 소유자와 공유받은 사람이 읽을 수 있고, 공유받은 사람에게는 readOnly를 표시한다. */
	@Transactional(readOnly = true)
	public NoteView getNote(final Long userId, final Long noteId) {
		final Note note = noteRepository.findById(noteId)
			.filter(candidate -> noteAccessPolicy.canRead(candidate, userId))
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		return new NoteView(note, noteAccessPolicy.isReadOnlyFor(note, userId));
	}

	/** 노트 수정. null인 항목은 바꾸지 않는다(본문을 비우려면 빈 문자열을 보낸다). 소유자만 가능하다. */
	@Transactional
	public Note updateNote(final Long userId, final Long noteId, final String title, final String content,
		final Long folderId) {
		return updateNote(userId, noteId, title, content, folderId, null);
	}

	@Transactional
	public Note updateNote(final Long userId, final Long noteId, final String title, final String content,
		final Long folderId, final java.util.Set<NoteTag> tags) {
		return updateNote(userId, noteId, title, content, folderId, tags, false, null);
	}

	@Transactional
	public Note updateNote(final Long userId, final Long noteId, final String title, final String content,
		final Long folderId, final java.util.Set<NoteTag> tags, final boolean calendarDateProvided,
		final LocalDate calendarDate) {
		final Note note = requireWritableNote(userId, noteId);
		final String previousTitle = note.getTitle();
		final String previousContent = note.getContent();
		if (title != null) {
			note.rename(normalizeTitle(title));
		}
		if (content != null) {
			note.changeContent(content);
		}
		if (folderId != null) {
			final Long projectId = projectIdFor(note);
			final NoteFolder target = projectId == null ? requireFolder(userId, folderId)
				: folderRepository.findByIdAndProjectId(folderId, projectId)
					.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
			note.moveTo(target.getId());
		}
		if (tags != null) note.setTags(tags);
		if (calendarDateProvided) note.setCalendarDate(calendarDate);
		if (!Objects.equals(previousTitle, note.getTitle()) || !Objects.equals(previousContent, note.getContent())) {
			knowledgeHubRegistrationService.markChanged(noteId);
		}
		final Long projectId = projectIdFor(note);
		if (projectId != null) activityRecorder.record(projectId);
		noteIndexPublisher.enqueueUpsert(note.getId());
		return note;
	}

	/** 노트 삭제. 연결과 공유 기록을 먼저 지운다. 소유자만 가능하다. */
	@Transactional
	public void deleteNote(final Long userId, final Long noteId) {
		final Note note = requireWritableNote(userId, noteId);
		final Long projectId = projectIdFor(note);
		knowledgeHubRegistrationService.unregisterNote(noteId);
		noteLinkRepository.deleteAll(noteLinkRepository.findAllByNoteIdOrderByIdAsc(noteId));
		noteShareRepository.deleteAll(noteShareRepository.findAllByNoteIdOrderByIdAsc(noteId));
		noteIndexPublisher.enqueueDelete(noteId);
		noteRepository.delete(note);
		if (projectId != null) activityRecorder.record(projectId);
	}

	@Transactional(readOnly = true)
	public List<NoteLink> listLinks(final Long userId, final Long noteId) {
		requireOwnedNote(userId, noteId);
		return noteLinkRepository.findAllByNoteIdOrderByIdAsc(noteId);
	}

	/** 노트에 업무·개인 일정·마일스톤을 연결한다. 본인 노트에만 연결하고, 대상은 볼 수 있는 항목만 허용한다. */
	@Transactional
	public NoteLink addLink(final Long userId, final Long noteId, final NoteLinkTargetType targetType,
		final Long targetId) {
		requireOwnedNote(userId, noteId);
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
		requireOwnedNote(userId, noteId);
		final NoteLink link = noteLinkRepository.findByIdAndNoteId(linkId, noteId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_LINK_NOT_FOUND));
		noteLinkRepository.delete(link);
	}

	/** 대상이 없거나 볼 수 없으면 같은 404로 응답해 존재 여부를 드러내지 않는다. */
	private void requireLinkableTarget(final Long userId, final NoteLinkTargetType targetType, final Long targetId) {
		if (targetType == NoteLinkTargetType.KNOWLEDGE) {
			throw new CustomException(ErrorCode.NOTE_LINK_TARGET_NOT_FOUND);
		}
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

	/** 노트를 Markdown 파일로 내보낸다. 소유자만 가능하며 공유받은 사람은 읽기 전용이라 내보낼 수 없다. */
	@Transactional(readOnly = true)
	public NoteExportResult exportMarkdown(final Long userId, final Long noteId) {
		final Note note = requireWritableNote(userId, noteId);
		final String body = note.getContent() == null ? "" : note.getContent();
		return new NoteExportResult(note.getTitle() + ".md", "# " + note.getTitle() + "\n\n" + body + "\n");
	}

	private void requireNoCycle(final Long userId, final Long folderId, final Long parentId) {
		Long cursor = parentId;
		while (cursor != null) {
			if (cursor.equals(folderId)) {
				throw new CustomException(ErrorCode.NOTE_FOLDER_CYCLE);
			}
			cursor = requireFolder(userId, cursor).getParentId();
		}
	}

	private NoteFolder ensureInbox(final Long userId) {
		return folderRepository.findFirstByUserIdAndProjectIdIsNullAndDefaultFolderTrue(userId)
			.orElseGet(() -> folderRepository.save(NoteFolder.of(userId, null, INBOX_NAME, 0, true)));
	}

	private NoteFolder requireFolder(final Long userId, final Long folderId) {
		return folderRepository.findByIdAndUserIdAndProjectIdIsNull(folderId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
	}

	private void requireProjectNoteFolderEditor(final Long userId, final Long projectId) {
		accessPolicy.getVisibleProject(userId, projectId);
		if (!projectFeatureAssignmentRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.NOTE)) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
		projectActionGate.require(userId, projectId, ProjectAction.NOTE_EDIT);
	}

	private NoteFolder requireProjectFolder(final Long projectId, final Long folderId) {
		return folderRepository.findByIdAndProjectId(folderId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
	}

	/** 소유자의 노트만 돌려준다. 그 밖에는 존재를 숨기려고 404다. */
	private Note requireOwnedNote(final Long userId, final Long noteId) {
		return noteRepository.findByIdAndUserId(noteId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
	}

	/**
	 * 수정·삭제·내보내기용. 소유자면 통과하고, 공유받은 사람이면 읽기 전용이라 403을,
	 * 아무 권한도 없으면 404를 준다. 공유받은 사람은 이미 노트를 알고 있으므로 403이 존재를 새로 알리지 않는다.
	 */
	private Note requireWritableNote(final Long userId, final Long noteId) {
		final Note note = noteRepository.findById(noteId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		final Long projectId = projectIdFor(note);
		if (projectId != null) {
			if (!noteAccessPolicy.canRead(note, userId)
				|| !noteShareRepository.existsByNoteIdAndShareTypeAndTargetId(noteId, NoteShareType.PROJECT, projectId)) {
				throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
			}
			final ProjectPermissionScope scope = projectActionGate.require(userId, projectId, ProjectAction.NOTE_EDIT);
			if (scope == ProjectPermissionScope.ALL || (scope == ProjectPermissionScope.OWN && note.getUserId().equals(userId))) {
				return note;
			}
			throw new CustomException(ErrorCode.NOTE_READ_ONLY);
		}
		if (noteAccessPolicy.isOwner(note, userId)) {
			return note;
		}
		if (noteAccessPolicy.canRead(note, userId)) {
			throw new CustomException(ErrorCode.NOTE_READ_ONLY);
		}
		throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
	}

	private Long projectIdFor(final Note note) {
		if (note.getFolderId() == null) return null;
		return folderRepository.findById(note.getFolderId()).map(NoteFolder::getProjectId).orElse(null);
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
