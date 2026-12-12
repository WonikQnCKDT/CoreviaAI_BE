package org.wonik.coreviaai_be.domain.note.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubRegistrationService;
import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.entity.NoteShare;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.note.repository.NoteShareRepository;
import org.wonik.coreviaai_be.domain.note.service.result.NoteShareView;
import org.wonik.coreviaai_be.domain.note.service.result.SharedNoteView;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 개인 노트 공유(FR-PSN-05). 공유는 읽기 권한만 준다.
 * 공유 관리(추가·조회·해제)는 소유자만 하고, 공유받은 사람의 읽기 권한은 노트를 읽을 때마다 다시 판정한다(NoteAccessPolicy).
 */
@Service
@RequiredArgsConstructor
public class NoteShareService {

	private final NoteRepository noteRepository;
	private final NoteShareRepository shareRepository;
	private final NoteAccessPolicy accessPolicy;
	private final UserRepository userRepository;
	private final ProjectMemberRepository projectMemberRepository;
	private final ProjectRepository projectRepository;
	private final AuditLogger auditLogger;
	private final KnowledgeHubRegistrationService knowledgeHubRegistrationService;
	private final Clock clock;

	/**
	 * 노트를 사용자 또는 프로젝트에 읽기 전용으로 공유한다.
	 * 사용자는 활성 일반 사용자만(관리자 계정 제외, 사용자 검색 API와 같은 기준), 프로젝트는 요청자가 멤버인 프로젝트만 허용한다.
	 */
	@Transactional
	public NoteShareView share(final AuditActor actor, final Long ownerId, final Long noteId,
		final NoteShareType shareType, final Long targetId) {
		requireOwnedNote(ownerId, noteId);
		requireValidTarget(ownerId, shareType, targetId);
		if (shareRepository.existsByNoteIdAndShareTypeAndTargetId(noteId, shareType, targetId)) {
			throw new CustomException(ErrorCode.NOTE_SHARE_DUPLICATED);
		}
		final NoteShare share;
		try {
			share = shareRepository.saveAndFlush(
				NoteShare.of(noteId, shareType, targetId, ownerId, Instant.now(clock)));
		} catch (final DataIntegrityViolationException e) {
			throw new CustomException(ErrorCode.NOTE_SHARE_DUPLICATED, e);
		}
		auditLogger.record(actor, AuditAction.NOTE_SHARE_ADDED, AuditTargetType.NOTE, noteId,
			AuditChanges.create().value("shareType", shareType.name()).value("targetId", targetId));
		return new NoteShareView(share, targetNames(ownerId, List.of(share)).get(share.getId()));
	}

	/** 공유 목록. 소유자만 볼 수 있다. */
	@Transactional(readOnly = true)
	public List<NoteShareView> listShares(final Long ownerId, final Long noteId) {
		requireOwnedNote(ownerId, noteId);
		final List<NoteShare> shares = shareRepository.findAllByNoteIdOrderByIdAsc(noteId);
		final Map<Long, String> names = targetNames(ownerId, shares);
		return shares.stream()
			.map(share -> new NoteShareView(share, names.get(share.getId())))
			.toList();
	}

	/** 공유 해제. 해제하면 그 사람의 읽기 권한은 바로 사라진다. */
	@Transactional
	public void revoke(final AuditActor actor, final Long ownerId, final Long noteId, final Long shareId) {
		requireOwnedNote(ownerId, noteId);
		final NoteShare share = shareRepository.findByIdAndNoteId(shareId, noteId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_SHARE_NOT_FOUND));
		shareRepository.delete(share);
		knowledgeHubRegistrationService.unregisterNote(noteId);
		auditLogger.record(actor, AuditAction.NOTE_SHARE_REMOVED, AuditTargetType.NOTE, noteId,
			AuditChanges.create().value("shareType", share.getShareType().name())
				.value("targetId", share.getTargetId()));
	}

	/**
	 * 나에게 공유된 노트 목록(커서, id 내림차순). 본인 노트는 제외한다.
	 * 본인이 비활성 사용자면 목록을 비워 둔다(읽기 권한과 같은 기준).
	 */
	@Transactional(readOnly = true)
	public CursorPage<SharedNoteView> listSharedWithMe(final Long userId, final CursorPageRequest page) {
		if (!accessPolicy.isActiveUser(userId)) {
			return CursorPage.of(List.<Note>of(), page.size(), Note::getId)
				.map(note -> new SharedNoteView(note, null));
		}
		final CursorPage<Note> notes = CursorPage.of(
			shareRepository.findSharedWithUser(userId, page.cursorId(), NoteShareType.USER, NoteShareType.PROJECT,
				page.fetchPageable()),
			page.size(),
			Note::getId
		);
		final Set<Long> ownerIds = notes.items().stream().map(Note::getUserId).collect(Collectors.toSet());
		final Map<Long, String> ownerNames = userRepository.findAllById(ownerIds).stream()
			.collect(Collectors.toMap(User::getId, User::getName));
		return notes.map(note -> new SharedNoteView(note, ownerNames.get(note.getUserId())));
	}

	private void requireOwnedNote(final Long ownerId, final Long noteId) {
		noteRepository.findByIdAndUserId(noteId, ownerId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
	}

	private void requireValidTarget(final Long ownerId, final NoteShareType shareType, final Long targetId) {
		if (shareType == NoteShareType.USER) {
			if (targetId.equals(ownerId)) {
				throw new CustomException(ErrorCode.NOTE_SHARE_SELF_NOT_ALLOWED);
			}
			userRepository.findById(targetId)
				.filter(User::isActive)
				.filter(user -> user.getSystemRole() == SystemRole.USER)
				.orElseThrow(() -> new CustomException(ErrorCode.NOTE_SHARE_TARGET_NOT_FOUND));
			return;
		}
		// 멤버가 아니면 404로 같게 응답해 프로젝트 존재를 드러내지 않는다.
		if (!projectMemberRepository.existsByProjectIdAndUserId(targetId, ownerId)) {
			throw new CustomException(ErrorCode.NOTE_SHARE_TARGET_NOT_FOUND);
		}
	}

	/**
	 * 공유 행마다 대상 이름을 모아서 읽는다(사용자·프로젝트 각각 한 번씩).
	 * 프로젝트 이름은 소유자가 그 프로젝트를 볼 수 있을 때만 내보낸다. 멤버 전용 프로젝트는 멤버에서 빠진 뒤에도
	 * 이름이 노출되지 않도록 빈 문자열로 둔다(결함 9: 대외비 프로젝트 이름 노출).
	 */
	private Map<Long, String> targetNames(final Long ownerId, final List<NoteShare> shares) {
		final Set<Long> userIds = shares.stream()
			.filter(share -> share.getShareType() == NoteShareType.USER)
			.map(NoteShare::getTargetId).collect(Collectors.toSet());
		final Set<Long> projectIds = shares.stream()
			.filter(share -> share.getShareType() == NoteShareType.PROJECT)
			.map(NoteShare::getTargetId).collect(Collectors.toSet());
		final Map<Long, String> userNames = userRepository.findAllById(userIds).stream()
			.collect(Collectors.toMap(User::getId, User::getName));
		final User owner = userRepository.findById(ownerId).orElse(null);
		final Map<Long, String> projectNames = projectRepository.findAllById(projectIds).stream()
			.filter(project -> owner != null && accessPolicy.canViewProject(owner, project))
			.collect(Collectors.toMap(Project::getId, Project::getName));
		return shares.stream().collect(Collectors.toMap(NoteShare::getId, share ->
			share.getShareType() == NoteShareType.USER
				? nameOrEmpty(userNames.get(share.getTargetId()))
				: nameOrEmpty(projectNames.get(share.getTargetId()))));
	}

	private static String nameOrEmpty(final String name) {
		return name == null ? "" : name;
	}
}
