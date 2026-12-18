package org.wonik.coreviaai_be.domain.feature.board.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPost;
import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPostAttachment;
import org.wonik.coreviaai_be.domain.feature.board.pagination.BoardPostCursor;
import org.wonik.coreviaai_be.domain.feature.board.policy.BoardPostRules;
import org.wonik.coreviaai_be.domain.feature.board.repository.BoardPostAttachmentRepository;
import org.wonik.coreviaai_be.domain.feature.board.repository.BoardPostRepository;
import org.wonik.coreviaai_be.domain.feature.board.service.command.SaveBoardPostCommand;
import org.wonik.coreviaai_be.domain.feature.board.service.result.BoardPostResult;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFileRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import lombok.RequiredArgsConstructor;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import java.util.UUID;

/**
 * 프로젝트 게시판(FR-DOC-04). 조회는 공개 범위와 BOARD 기능, 쓰기는 BOARD_POST 행위 권한을 따른다.
 * PM(ALL)은 모든 글을 고치고, OWN은 작성자만 수정·삭제한다. 게이트를 통과한 멤버는 글을 만들고 작성자가 된다.
 * 변경 이력은 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BoardPostService {

	private final BoardPostRepository postRepository;
	private final BoardPostAttachmentRepository attachmentRepository;
	private final ProjectFileRepository fileRepository;
	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectActivityRecorder activityRecorder;
	private final EntityManager entityManager;
	private final Clock clock;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String BOARD_POST_CREATE = "BOARD_POST_CREATE";

	public CursorPage<BoardPostResult> findPage(
		final Long viewerId,
		final Long projectId,
		final String cursor,
		final int size
	) {
		requireReadable(viewerId, projectId);
		final BoardPostCursor decoded = BoardPostCursor.decode(cursor);
		final List<BoardPost> fetched = postRepository.findPage(projectId,
			decoded == null ? null : decoded.id(), decoded != null && decoded.pinned(),
			PageRequest.of(0, size + 1));
		final boolean hasNext = fetched.size() > size;
		final List<BoardPost> page = hasNext ? List.copyOf(fetched.subList(0, size)) : List.copyOf(fetched);
		final Map<Long, List<Long>> fileIds = fileIdsOf(page.stream().map(BoardPost::getId).toList());
		final List<BoardPostResult> items = page.stream()
			.map(post -> BoardPostResult.of(post, fileIds.getOrDefault(post.getId(), List.of())))
			.toList();
		final BoardPost last = hasNext ? page.get(page.size() - 1) : null;
		final String nextCursor = last == null ? null : BoardPostCursor.encode(last.isPinned(), last.getId());
		return new CursorPage<>(items, nextCursor, hasNext);
	}

	public BoardPostResult get(final Long viewerId, final Long projectId, final Long postId) {
		requireReadable(viewerId, projectId);
		final BoardPost post = getActive(projectId, postId);
		return BoardPostResult.of(post, fileIdsOf(post.getId()));
	}

	/** 같은 requestId 재전송에는 최초 등록 결과를 돌려주고 게시글을 다시 만들지 않는다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public BoardPostResult createIdempotent(final Long authorUserId, final UUID requestId, final Long projectId,
		final SaveBoardPostCommand command) {
		final Normalized normalized = normalize(command);
		final String hash = RequestFingerprint.of(projectId, normalized.title(), normalized.body(),
			normalized.pinned(), normalized.fileIds());
		return idempotentRequests.execute(authorUserId, BOARD_POST_CREATE, requestId, hash, BoardPostResult.class,
			() -> requireScope(authorUserId, projectId), () -> create(authorUserId, projectId, command));
	}

	@Transactional
	public BoardPostResult create(final Long authorUserId, final Long projectId, final SaveBoardPostCommand command) {
		requireScope(authorUserId, projectId);
		final Normalized normalized = normalize(command);
		requireProjectFiles(projectId, normalized.fileIds());
		final BoardPost post = postRepository.saveAndFlush(BoardPost.create(
			projectId, authorUserId, normalized.title(), normalized.body(), normalized.pinned()));
		replaceAttachments(post.getId(), normalized.fileIds());
		activityRecorder.record(projectId);
		return BoardPostResult.of(post, normalized.fileIds());
	}

	@Transactional
	public BoardPostResult update(
		final Long viewerId,
		final Long projectId,
		final Long postId,
		final long version,
		final SaveBoardPostCommand command
	) {
		final ProjectPermissionScope scope = requireScope(viewerId, projectId);
		final BoardPost post = getActiveForUpdate(projectId, postId);
		requireEditor(viewerId, scope, post);
		if (post.getVersion() != version) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
		final Normalized normalized = normalize(command);
		requireProjectFiles(projectId, normalized.fileIds());
		final boolean contentSame = post.sameContent(normalized.title(), normalized.body(), normalized.pinned());
		final boolean filesSame = fileIdsOf(post.getId()).equals(normalized.fileIds());
		post.change(normalized.title(), normalized.body(), normalized.pinned());
		if (!filesSame) {
			replaceAttachments(post.getId(), normalized.fileIds());
		}
		if (contentSame) {
			entityManager.lock(post, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
		}
		flush(postRepository);
		activityRecorder.record(projectId);
		return BoardPostResult.of(post, normalized.fileIds());
	}

	@Transactional
	public void delete(final Long viewerId, final Long projectId, final Long postId) {
		final ProjectPermissionScope scope = requireScope(viewerId, projectId);
		final BoardPost post = getActiveForUpdate(projectId, postId);
		requireEditor(viewerId, scope, post);
		post.softDelete(clock.instant());
		flush(postRepository);
		activityRecorder.record(projectId);
	}

	private void requireReadable(final Long viewerId, final Long projectId) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.BOARD)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
	}

	/** 쓰기 범위. 기능을 끄면 FEATURE_DISABLED, 멤버가 아니면 PROJECT_ACTION_FORBIDDEN. */
	private ProjectPermissionScope requireScope(final Long viewerId, final Long projectId) {
		requireReadable(viewerId, projectId);
		return actionGate.require(viewerId, projectId, ProjectAction.BOARD_POST);
	}

	private void requireEditor(final Long viewerId, final ProjectPermissionScope scope, final BoardPost post) {
		if (scope == ProjectPermissionScope.ALL) {
			return;
		}
		if (scope == ProjectPermissionScope.OWN && viewerId.equals(post.getAuthorUserId())) {
			return;
		}
		throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
	}

	private BoardPost getActive(final Long projectId, final Long postId) {
		return postRepository.findByIdAndProjectIdAndDeletedAtIsNull(postId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.BOARD_POST_NOT_FOUND));
	}

	private BoardPost getActiveForUpdate(final Long projectId, final Long postId) {
		try {
			return postRepository.findActiveForUpdate(postId, projectId)
				.orElseThrow(() -> new CustomException(ErrorCode.BOARD_POST_NOT_FOUND));
		} catch (final LockTimeoutException | PessimisticLockException ex) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION, ex);
		}
	}

	private void requireProjectFiles(final Long projectId, final List<Long> fileIds) {
		if (fileIds.isEmpty()) {
			return;
		}
		final List<ProjectFile> found = fileRepository.findAllByIdInAndProjectIdAndDeletedAtIsNull(fileIds, projectId);
		if (found.size() != fileIds.size()) {
			throw new CustomException(ErrorCode.PROJECT_FILE_NOT_FOUND);
		}
	}

	private void replaceAttachments(final Long postId, final List<Long> fileIds) {
		attachmentRepository.deleteByPostId(postId);
		attachmentRepository.flush();
		for (final Long fileId : fileIds) {
			attachmentRepository.save(BoardPostAttachment.of(postId, fileId));
		}
	}

	private List<Long> fileIdsOf(final Long postId) {
		return attachmentRepository.findByPostIdOrderByIdAsc(postId).stream()
			.map(BoardPostAttachment::getFileId)
			.toList();
	}

	private Map<Long, List<Long>> fileIdsOf(final List<Long> postIds) {
		final Map<Long, List<Long>> fileIds = new LinkedHashMap<>();
		if (postIds.isEmpty()) {
			return fileIds;
		}
		for (final BoardPostAttachment attachment : attachmentRepository.findByPostIdInOrderByIdAsc(postIds)) {
			fileIds.computeIfAbsent(attachment.getPostId(), id -> new ArrayList<>()).add(attachment.getFileId());
		}
		return fileIds;
	}

	private Normalized normalize(final SaveBoardPostCommand command) {
		if (command == null) {
			throw new CustomException(ErrorCode.INVALID_BOARD_POST);
		}
		return new Normalized(
			BoardPostRules.title(command.title()),
			BoardPostRules.body(command.body()),
			BoardPostRules.pinned(command.pinned()),
			BoardPostRules.fileIds(command.fileIds()));
	}

	private void flush(final BoardPostRepository repository) {
		try {
			repository.flush();
		} catch (final OptimisticLockingFailureException ex) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION, ex);
		}
	}

	private record Normalized(String title, String body, boolean pinned, List<Long> fileIds) {
	}
}
