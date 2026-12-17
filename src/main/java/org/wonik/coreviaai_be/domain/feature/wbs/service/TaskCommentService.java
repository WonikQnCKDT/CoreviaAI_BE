package org.wonik.coreviaai_be.domain.feature.wbs.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationTargetType;
import org.wonik.coreviaai_be.domain.system.notification.entity.NotificationType;
import org.wonik.coreviaai_be.domain.system.notification.service.NotificationService;
import org.wonik.coreviaai_be.domain.system.notification.service.command.PublishNotification;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskComment;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskMention;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.TaskCommentContent;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsTaskAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.TaskCommentRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.TaskMentionRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskCommentResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.entity.UserStatus;
import org.wonik.global.user.repository.UserRepository;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

/**
 * 업무 코멘트·멘션(FR-TSK-06). 수행 이력은 여기서 바꾸지 않는다.
 * 멘션 대상에게는 인앱 알림을 같은 트랜잭션에서 쌓고, 본인 멘션은 NotificationService가 건너뛴다.
 */
@Service
@RequiredArgsConstructor
public class TaskCommentService {

	private final WbsTaskAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final WbsTaskRepository taskRepository;
	private final TaskCommentRepository commentRepository;
	private final TaskMentionRepository mentionRepository;
	private final ProjectMemberRepository memberRepository;
	private final UserRepository userRepository;
	private final UserNameReader userNameReader;
	private final NotificationService notificationService;
	private final Clock clock;
	private final EntityManager entityManager;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String TASK_COMMENT_CREATE = "TASK_COMMENT_CREATE";

	/**
	 * 같은 requestId 재전송에는 최초 등록 결과를 돌려주고 코멘트·멘션 알림을 다시 만들지 않는다.
	 * 같은 requestId에 다른 업무·내용이면 409.
	 */
	@Transactional
	public TaskCommentResult create(
		final Long userId,
		final Long projectId,
		final Long taskId,
		final UUID requestId,
		final String content,
		final List<Long> mentionUserIds
	) {
		final String normalized = TaskCommentContent.normalize(content);
		final List<Long> mentionRequest = TaskCommentContent.mentionIds(mentionUserIds);
		final String hash = RequestFingerprint.of(projectId, taskId, normalized, mentionRequest);
		return idempotentRequests.execute(userId, TASK_COMMENT_CREATE, requestId, hash, TaskCommentResult.class,
			() -> writableTask(userId, projectId, taskId), () -> createOnce(userId, projectId, taskId, normalized, mentionRequest));
	}

	private TaskCommentResult createOnce(final Long userId, final Long projectId, final Long taskId,
		final String normalized, final List<Long> mentionRequest) {
		final WbsTask task = writableTask(userId, projectId, taskId);
		final List<Long> mentions = requireMentionable(projectId, mentionRequest);
		final TaskComment comment = commentRepository.save(TaskComment.create(taskId, userId, normalized));
		entityManager.flush();
		replaceMentions(comment.getId(), List.of(), mentions);
		notifyMentions(userId, task, mentions);
		return toResponse(comment, mentions, userNameReader.namesOf(List.of(userId)));
	}

	@Transactional(readOnly = true)
	public CursorPage<TaskCommentResult> findPage(
		final Long userId,
		final Long projectId,
		final Long taskId,
		final CursorPageRequest page
	) {
		readableTask(userId, projectId, taskId);
		final List<TaskComment> fetched = commentRepository.findActivePage(taskId, page.cursorId(), page.fetchPageable());
		final CursorPage<TaskComment> comments = CursorPage.of(fetched, page.size(), TaskComment::getId);
		return new CursorPage<>(toResponses(comments.items()), comments.nextCursor(), comments.hasNext());
	}

	@Transactional
	public TaskCommentResult update(
		final Long userId,
		final Long projectId,
		final Long taskId,
		final Long commentId,
		final String content,
		final List<Long> mentionUserIds
	) {
		final WbsTask task = writableTask(userId, projectId, taskId);
		final TaskComment comment = activeComment(taskId, commentId);
		requireAuthor(comment, userId);
		final String normalized = TaskCommentContent.normalize(content);
		final List<Long> mentions = requireMentionable(projectId, TaskCommentContent.mentionIds(mentionUserIds));
		final List<Long> previous = mentionIdsOf(List.of(comment.getId())).getOrDefault(comment.getId(), List.of());
		if (normalized.equals(comment.getContent()) && previous.equals(mentions)) {
			return toResponse(comment, mentions, userNameReader.namesOf(List.of(userId)));
		}
		comment.rewrite(normalized);
		final List<Long> added = new ArrayList<>();
		final Set<Long> before = new HashSet<>(previous);
		for (final Long mentioned : mentions) {
			if (!before.contains(mentioned)) {
				added.add(mentioned);
			}
		}
		replaceMentions(comment.getId(), previous, mentions);
		notifyMentions(userId, task, added);
		return toResponse(comment, mentions, userNameReader.namesOf(List.of(userId)));
	}

	@Transactional
	public void delete(final Long userId, final Long projectId, final Long taskId, final Long commentId) {
		writableTask(userId, projectId, taskId);
		final TaskComment comment = activeComment(taskId, commentId);
		requireAuthor(comment, userId);
		comment.markDeleted(clock.instant());
	}

	private WbsTask readableTask(final Long userId, final Long projectId, final Long taskId) {
		accessPolicy.getReadableProject(userId, projectId, WbsTaskAccessPolicy.TASK_FEATURES);
		return taskRepository.findByIdAndProjectId(taskId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.WBS_TASK_NOT_FOUND));
	}

	private WbsTask writableTask(final Long userId, final Long projectId, final Long taskId) {
		final WbsTask task = readableTask(userId, projectId, taskId);
		final ProjectPermissionScope scope = actionGate.require(userId, projectId, ProjectAction.COMMENT_WRITE);
		if (scope == ProjectPermissionScope.OWN && !task.isAssignedTo(userId)) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		return task;
	}

	private TaskComment activeComment(final Long taskId, final Long commentId) {
		final TaskComment comment = commentRepository.findByIdAndTaskId(commentId, taskId)
			.orElseThrow(() -> new CustomException(ErrorCode.TASK_COMMENT_NOT_FOUND));
		if (!comment.isActive()) {
			throw new CustomException(ErrorCode.TASK_COMMENT_NOT_FOUND);
		}
		return comment;
	}

	private static void requireAuthor(final TaskComment comment, final Long userId) {
		if (!comment.isWrittenBy(userId)) {
			throw new CustomException(ErrorCode.TASK_COMMENT_FORBIDDEN);
		}
	}

	private List<Long> requireMentionable(final Long projectId, final List<Long> userIds) {
		if (userIds.isEmpty()) {
			return userIds;
		}
		final List<User> users = userRepository.findAllById(userIds);
		if (users.size() != userIds.size()
			|| users.stream().anyMatch(user -> user.getStatus() != UserStatus.ACTIVE)) {
			throw new CustomException(ErrorCode.INVALID_TASK_MENTION);
		}
		final Set<Long> members = new HashSet<>();
		for (final ProjectMember member : memberRepository.findAllByProjectIdAndUserIdIn(projectId, userIds)) {
			members.add(member.getUserId());
		}
		if (!members.containsAll(userIds)) {
			throw new CustomException(ErrorCode.INVALID_TASK_MENTION);
		}
		return userIds;
	}

	private void replaceMentions(final Long commentId, final List<Long> previous, final List<Long> next) {
		if (previous.equals(next)) {
			return;
		}
		if (!previous.isEmpty()) {
			mentionRepository.deleteByCommentId(commentId);
			entityManager.flush();
		}
		final var now = clock.instant();
		for (final Long userId : next) {
			mentionRepository.save(TaskMention.of(commentId, userId, now));
		}
	}

	private void notifyMentions(final Long actorUserId, final WbsTask task, final List<Long> mentionedUserIds) {
		for (final Long mentionedUserId : mentionedUserIds) {
			notificationService.publish(new PublishNotification(
				mentionedUserId,
				actorUserId,
				NotificationType.MENTIONED,
				task.getProjectId(),
				NotificationTargetType.TASK,
				task.getId(),
				"notification.mentioned",
				Map.of("taskName", task.getName())
			));
		}
	}

	private List<TaskCommentResult> toResponses(final List<TaskComment> comments) {
		if (comments.isEmpty()) {
			return List.of();
		}
		final List<Long> commentIds = comments.stream().map(TaskComment::getId).toList();
		final Map<Long, List<Long>> mentions = mentionIdsOf(commentIds);
		final Map<Long, String> names = userNameReader.namesOf(comments.stream().map(TaskComment::getAuthorUserId).toList());
		return comments.stream()
			.map(comment -> toResponse(comment, mentions.getOrDefault(comment.getId(), List.of()), names))
			.toList();
	}

	private Map<Long, List<Long>> mentionIdsOf(final List<Long> commentIds) {
		final Map<Long, List<Long>> mentions = new LinkedHashMap<>();
		for (final TaskMention mention : mentionRepository.findAllByCommentIdInOrderByIdAsc(commentIds)) {
			mentions.computeIfAbsent(mention.getCommentId(), ignored -> new ArrayList<>())
				.add(mention.getMentionedUserId());
		}
		return mentions;
	}

	private static TaskCommentResult toResponse(
		final TaskComment comment,
		final List<Long> mentionUserIds,
		final Map<Long, String> names
	) {
		return new TaskCommentResult(
			comment.getId(),
			comment.getTaskId(),
			comment.getAuthorUserId(),
			names.get(comment.getAuthorUserId()),
			comment.getContent(),
			List.copyOf(mentionUserIds),
			comment.getCreatedAt(),
			comment.getUpdatedAt()
		);
	}
}
