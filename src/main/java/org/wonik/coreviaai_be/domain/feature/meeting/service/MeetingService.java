package org.wonik.coreviaai_be.domain.feature.meeting.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.ActionItem;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting.ActionItemValue;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting.AttendeeValue;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.MeetingAttendee;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.MeetingDecision;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.coreviaai_be.domain.feature.meeting.pagination.MeetingCursor;
import org.wonik.coreviaai_be.domain.feature.meeting.policy.MeetingAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.MeetingRepository;
import org.wonik.coreviaai_be.domain.feature.meeting.service.command.ConvertActionItemCommand;
import org.wonik.coreviaai_be.domain.feature.meeting.service.command.MeetingActionItemCommand;
import org.wonik.coreviaai_be.domain.feature.meeting.service.command.MeetingAttendeeCommand;
import org.wonik.coreviaai_be.domain.feature.meeting.service.command.SaveMeetingCommand;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.ActionItemTaskResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingAttendeeResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingSummaryResult;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.service.ProjectActivityRecorder;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.service.OverloadDetectionService;
import org.wonik.coreviaai_be.domain.management.risk.service.result.DetectedRisk;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskDetails;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.service.WbsTaskService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.CreateWbsTaskCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsTaskChange;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.user.entity.UserStatus;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/** FR-DOC-01 회의록 작성·수정·검색과 작성자/PM 권한을 한 트랜잭션 경계에서 처리한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeetingService {
	private final ProjectActivityRecorder activityRecorder;

	public static final int MAX_ATTENDEES = 100;
	public static final int MAX_DECISIONS = 100;
	public static final int MAX_ACTION_ITEMS = 100;
	private static final String LIKE_ESCAPE = "\\";
	/** 첫 페이지 커서. 모든 회의 일시보다 뒤라서 조건이 항상 참이 된다. PostgreSQL timestamp 범위 안의 값이다. */
	private static final Instant FIRST_PAGE_HELD_AT = Instant.parse("9999-12-31T23:59:59Z");
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private static final String MEETING_CREATE = "MEETING_CREATE";
	private static final String ACTION_ITEM_CONVERT = "ACTION_ITEM_CONVERT";
	private static final String OVERLOAD_WARNING = "담당자의 예상 공수가 가용 인일을 초과합니다. 일정이나 담당을 확인해 주세요";

	private final MeetingRepository meetingRepository;
	private final IdempotentRequestExecutor idempotentRequests;
	private final MeetingAccessPolicy accessPolicy;
	private final UserRepository userRepository;
	private final AuditLogger auditLogger;
	private final EntityManager entityManager;
	private final WbsTaskService wbsTaskService;
	private final OverloadDetectionService overloadDetectionService;
	private final Clock clock;

	public CursorPage<MeetingSummaryResult> findPage(
		final Long viewerId,
		final Long projectId,
		final String keyword,
		final String cursor,
		final int size
	) {
		accessPolicy.getReadableProject(viewerId, projectId);
		final String normalizedKeyword = normalizeKeyword(keyword);
		final MeetingCursor decoded = MeetingCursor.decode(cursor, projectId, normalizedKeyword);
		// 첫 페이지도 null 대신 센티널 커서를 넘긴다. PostgreSQL은 null 파라미터의 타입을 알 수 없어 쿼리를 실패시킨다.
		final Instant cursorHeldAt = decoded == null ? FIRST_PAGE_HELD_AT : decoded.heldAt();
		final long cursorId = decoded == null ? Long.MAX_VALUE : decoded.id();
		final List<Meeting> fetched = meetingRepository.searchPage(projectId,
			cursorHeldAt, cursorId, likePattern(normalizedKeyword), PageRequest.of(0, size + 1));
		final boolean hasNext = fetched.size() > size;
		final List<Meeting> page = hasNext ? List.copyOf(fetched.subList(0, size)) : List.copyOf(fetched);
		final Map<Long, User> users = usersById(page.stream().map(Meeting::getAuthorUserId).collect(Collectors.toSet()));
		final List<MeetingSummaryResult> items = page.stream()
			.map(meeting -> MeetingSummaryResult.from(meeting, users.get(meeting.getAuthorUserId()).getName()))
			.toList();
		final Meeting last = hasNext ? page.get(page.size() - 1) : null;
		final String nextCursor = last == null ? null
			: MeetingCursor.encode(projectId, normalizedKeyword, last.getHeldAt(), last.getId());
		return new CursorPage<>(items, nextCursor, hasNext);
	}

	public MeetingDetailResult get(final Long viewerId, final Long projectId, final Long meetingId) {
		accessPolicy.getReadableProject(viewerId, projectId);
		return detail(getMeeting(projectId, meetingId));
	}

	/**
	 * 같은 requestId 재전송에는 최초 등록 결과를 그대로 돌려주고 회의록을 다시 만들지 않는다.
	 * 같은 requestId에 다른 입력이면 409.
	 */
	@Transactional
	public MeetingDetailResult create(
		final Long authorUserId,
		final Long projectId,
		final UUID requestId,
		final SaveMeetingCommand command
	) {
		accessPolicy.getWritableProject(authorUserId, projectId);
		final PreparedMeeting prepared = prepare(command);
		if (requestId == null) {
			throw new CustomException(ErrorCode.INVALID_MEETING_CONTENT);
		}
		return idempotentRequests.execute(authorUserId, MEETING_CREATE, requestId, MeetingRequestHash.of(command),
			MeetingDetailResult.class, () -> accessPolicy.getWritableProject(authorUserId, projectId), () -> {
				validateReferencedUsers(prepared);
				final Meeting meeting = Meeting.create(projectId, prepared.title(), command.heldAt(), command.content(),
					authorUserId);
				apply(meeting, prepared);
				meetingRepository.saveAndFlush(meeting);
				activityRecorder.record(projectId);
				return detail(meeting);
			});
	}

	@Transactional
	public MeetingDetailResult update(
		final Long viewerId,
		final Long projectId,
		final Long meetingId,
		final long version,
		final SaveMeetingCommand command
	) {
		accessPolicy.getReadableProject(viewerId, projectId);
		final Meeting meeting = getMeetingForUpdate(projectId, meetingId);
		accessPolicy.requireEditor(viewerId, meeting);
		if (meeting.getVersion() != version) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
		final PreparedMeeting prepared = prepare(command);
		validateReferencedUsers(prepared);
		if (Objects.equals(meeting.getTitle(), prepared.title())
			&& Objects.equals(meeting.getHeldAt(), command.heldAt())
			&& Objects.equals(meeting.getContent(), command.content())) {
			entityManager.lock(meeting, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		}
		meeting.changeDetails(prepared.title(), command.heldAt(), command.content());
		apply(meeting, prepared);
		meetingRepository.flush();
		activityRecorder.record(projectId);
		return detail(meeting);
	}

	@Transactional
	public void delete(final AuditActor actor, final Long projectId, final Long meetingId) {
		accessPolicy.getReadableProject(actor.userId(), projectId);
		final Meeting meeting = getMeetingForUpdate(projectId, meetingId);
		accessPolicy.requireEditor(actor.userId(), meeting);
		requireReplaceable(meeting);
		meetingRepository.delete(meeting);
		meetingRepository.flush();
		activityRecorder.record(projectId);
		auditLogger.record(actor, AuditAction.MEETING_DELETED, AuditTargetType.MEETING, meetingId,
			AuditChanges.create().value("projectId", projectId).value("title", meeting.getTitle()));
	}

	/** 같은 requestId 재전송에는 최초 전환 결과를 돌려주고 업무를 다시 만들지 않는다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public ActionItemTaskResult convertActionItemIdempotent(final AuditActor actor, final UUID requestId,
		final Long projectId, final Long meetingId, final Long actionItemId, final ConvertActionItemCommand command) {
		final String effort = command.estimatedEffort() == null ? null
			: command.estimatedEffort().stripTrailingZeros().toPlainString();
		final String hash = RequestFingerprint.of(projectId, meetingId, actionItemId, command.version(),
			command.assigneeUserId(), command.dueDate(), effort, command.phaseId());
		return idempotentRequests.execute(actor.userId(), ACTION_ITEM_CONVERT, requestId, hash,
			ActionItemTaskResult.class,
			() -> {
				accessPolicy.getReadableProject(actor.userId(), projectId);
				wbsTaskService.requireTopLevelCreator(actor.userId(), projectId);
			},
			() -> convertActionItem(actor, projectId, meetingId, actionItemId, command));
	}

	/**
	* 액션아이템을 WBS 업무로 전환한다(FR-DOC-03). PM만 할 수 있다. 회의록 행을 잠근 뒤 version과 항목 상태를 확인하고,
	* 업무를 만든 다음 항목을 전환 상태로 바꾼다. 전환하면 회의록 version이 올라가 낡은 요청은 409가 된다.
	*/
	@Transactional
	public ActionItemTaskResult convertActionItem(
		final AuditActor actor,
		final Long projectId,
		final Long meetingId,
		final Long actionItemId,
		final ConvertActionItemCommand command
	) {
		final Project project = accessPolicy.getReadableProject(actor.userId(), projectId);
		final Meeting meeting = getMeetingForUpdate(projectId, meetingId);
		if (meeting.getVersion() != command.version()) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
		final ActionItem item = meeting.getActionItems().stream()
			.filter(candidate -> actionItemId.equals(candidate.getId()))
			.findFirst()
			.orElseThrow(() -> new CustomException(ErrorCode.ACTION_ITEM_NOT_FOUND));
		item.requireConvertible();

		final LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
		final TaskDetails details = new TaskDetails(
			taskName(item.getContent()),
			taskDescription(item.getContent()),
			command.assigneeUserId(),
			startDateFor(today, command.dueDate(), project.getStartDate()),
			command.dueDate(),
			command.estimatedEffort());
		final WbsTaskChange change = wbsTaskService.create(actor, projectId,
			new CreateWbsTaskCommand(command.phaseId(), null, details, null));

		item.convertToTask(change.taskId(), actor.userId(), clock.instant());
		entityManager.lock(meeting, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
		meetingRepository.flush();
		final List<String> warnings = overloadWarnings(
			overloadDetectionService.detectForProject(projectId, today),
			command.assigneeUserId());
		return new ActionItemTaskResult(change.taskId(), detail(meeting), warnings);
	}

	/** 업무 이름은 200자(코드포인트 기준)까지만 쓰고, 넘치는 원문은 설명에 그대로 둔다. */
	static String taskName(final String content) {
		if (content.codePointCount(0, content.length()) <= WbsTask.NAME_MAX_LENGTH) {
			return content;
		}
		return content.substring(0, content.offsetByCodePoints(0, WbsTask.NAME_MAX_LENGTH));
	}

	static String taskDescription(final String content) {
		return content.codePointCount(0, content.length()) <= WbsTask.NAME_MAX_LENGTH ? null : content;
	}

	/**
	 * 시작일은 오늘과 기한 중 이른 날로 하되, 프로젝트 시작일보다 앞서지 않게 맞춘다.
	 * 기한이 과거이거나 프로젝트 기간 밖이면 WBS 기간 규칙이 400으로 거부한다.
	 */
	static LocalDate startDateFor(final LocalDate today, final LocalDate dueDate, final LocalDate projectStart) {
		final LocalDate earliest = today.isBefore(dueDate) ? today : dueDate;
		return projectStart != null && earliest.isBefore(projectStart) ? projectStart : earliest;
	}

	/** 담당자의 가용 인일 초과(FR-AIR-03) 판정만 골라 경고 문구로 바꾼다. 담당자가 없으면 경고도 없다. */
	static List<String> overloadWarnings(final List<DetectedRisk> risks, final Long assigneeUserId) {
		if (assigneeUserId == null) {
			return List.of();
		}
		return risks.stream()
			.filter(risk -> risk.targetType() == RiskTargetType.USER && assigneeUserId.equals(risk.targetId()))
			.map(risk -> OVERLOAD_WARNING)
			.toList();
	}

	private PreparedMeeting prepare(final SaveMeetingCommand command) {
		if (command == null || command.heldAt() == null || command.title() == null
			|| command.attendees() == null || command.decisions() == null || command.actionItems() == null
			|| command.attendees().size() > MAX_ATTENDEES || command.decisions().size() > MAX_DECISIONS
			|| command.actionItems().size() > MAX_ACTION_ITEMS
			|| command.content() != null && command.content().length() > Meeting.CONTENT_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_MEETING_CONTENT);
		}
		final String title = command.title().strip();
		if (title.isEmpty() || title.length() > Meeting.TITLE_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_MEETING_CONTENT);
		}

		final List<AttendeeValue> attendees = prepareAttendees(command.attendees());
		final List<String> decisions = command.decisions().stream().map(MeetingService::meetingItem).toList();
		final List<ActionItemValue> actionItems = command.actionItems().stream()
			.map(item -> new ActionItemValue(meetingItem(item.content()), item.assigneeUserId(), item.dueDate()))
			.toList();
		return new PreparedMeeting(title, attendees, decisions, actionItems);
	}

	private void validateReferencedUsers(final PreparedMeeting prepared) {
		final Set<Long> referencedUsers = prepared.attendees().stream().map(AttendeeValue::userId)
			.filter(id -> id != null).collect(Collectors.toSet());
		prepared.actionItems().stream().map(ActionItemValue::assigneeUserId).filter(id -> id != null)
			.forEach(referencedUsers::add);
		validateActiveUsers(referencedUsers);
	}

	private static List<AttendeeValue> prepareAttendees(final List<MeetingAttendeeCommand> commands) {
		final List<AttendeeValue> values = new ArrayList<>();
		final Set<Long> userIds = new HashSet<>();
		final Set<String> externalNames = new HashSet<>();
		for (final MeetingAttendeeCommand command : commands) {
			if (command == null || (command.userId() == null) == (command.externalName() == null)) {
				throw new CustomException(ErrorCode.INVALID_MEETING_ATTENDEE);
			}
			if (command.userId() != null) {
				if (command.userId() <= 0 || !userIds.add(command.userId())) {
					throw new CustomException(ErrorCode.INVALID_MEETING_ATTENDEE);
				}
				values.add(new AttendeeValue(command.userId(), null));
				continue;
			}
			final String externalName = command.externalName().strip();
			if (externalName.isEmpty() || externalName.length() > MeetingAttendee.EXTERNAL_NAME_MAX_LENGTH
				|| !externalNames.add(externalName.toLowerCase(Locale.ROOT))) {
				throw new CustomException(ErrorCode.INVALID_MEETING_ATTENDEE);
			}
			values.add(new AttendeeValue(null, externalName));
		}
		return List.copyOf(values);
	}

	private void validateActiveUsers(final Set<Long> userIds) {
		if (userIds.isEmpty()) {
			return;
		}
		final List<User> users = userRepository.findAllById(userIds);
		if (users.size() != userIds.size() || users.stream().anyMatch(user -> user.getStatus() != UserStatus.ACTIVE)) {
			throw new CustomException(ErrorCode.INVALID_MEETING_ATTENDEE);
		}
	}

	private static String meetingItem(final String content) {
		if (content == null) {
			throw new CustomException(ErrorCode.INVALID_MEETING_CONTENT);
		}
		final String normalized = content.strip();
		if (normalized.isEmpty() || normalized.length() > MeetingDecision.CONTENT_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_MEETING_CONTENT);
		}
		return normalized;
	}

	/** 수정은 업무 연결·승인·후속 생성 항목을 보존하고 나머지 결정사항·액션아이템만 교체한다. */
	private static void apply(final Meeting meeting, final PreparedMeeting prepared) {
		meeting.replaceAttendees(prepared.attendees());
		meeting.replaceManualDecisions(prepared.decisions());
		meeting.replaceManualActionItems(prepared.actionItems());
	}

	private Meeting getMeeting(final Long projectId, final Long meetingId) {
		return meetingRepository.findByIdAndProjectId(meetingId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.MEETING_NOT_FOUND));
	}

	private Meeting getMeetingForUpdate(final Long projectId, final Long meetingId) {
		return meetingRepository.findForUpdate(meetingId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.MEETING_NOT_FOUND));
	}

	/** 후속 기능이 생성한 항목의 출처·업무 연결을 전체 교체로 잃지 않도록 차단한다. */
	private static void requireReplaceable(final Meeting meeting) {
		if (meeting.getDecisions().stream().anyMatch(item -> item.getSource() != MeetingItemSource.MANUAL)
			|| meeting.getActionItems().stream().anyMatch(item -> item.getSource() != MeetingItemSource.MANUAL
				|| item.getStatus() != ActionItemStatus.OPEN || item.getTaskId() != null
				|| item.getApprovedBy() != null || item.getApprovedAt() != null)) {
			throw new CustomException(ErrorCode.MEETING_ITEMS_PROTECTED);
		}
	}

	private MeetingDetailResult detail(final Meeting meeting) {
		final Set<Long> userIds = new HashSet<>();
		userIds.add(meeting.getAuthorUserId());
		meeting.getAttendees().stream().map(MeetingAttendee::getUserId).filter(id -> id != null).forEach(userIds::add);
		meeting.getActionItems().stream().map(ActionItem::getAssigneeUserId).filter(id -> id != null)
			.forEach(userIds::add);
		final Map<Long, User> users = usersById(userIds);
		final List<MeetingAttendeeResult> attendees = meeting.getAttendees().stream().map(attendee -> {
			final boolean external = attendee.getUserId() == null;
			final String name = external ? attendee.getExternalName() : users.get(attendee.getUserId()).getName();
			return new MeetingAttendeeResult(attendee.getId(), attendee.getUserId(), name, external);
		}).toList();
		final List<MeetingDecisionResult> decisions = meeting.getDecisions().stream()
			.map(decision -> new MeetingDecisionResult(decision.getId(), decision.getContent(),
				decision.getSortOrder(), decision.getSource()))
			.toList();
		final List<MeetingActionItemResult> actionItems = meeting.getActionItems().stream().map(item ->
			new MeetingActionItemResult(item.getId(), item.getContent(), item.getAssigneeUserId(),
				item.getAssigneeUserId() == null ? null : users.get(item.getAssigneeUserId()).getName(),
				item.getDueDate(), item.getStatus(), item.getSource(), item.getTaskId())).toList();
		return new MeetingDetailResult(meeting.getId(), meeting.getProjectId(), meeting.getTitle(), meeting.getHeldAt(),
			meeting.getContent(), meeting.getAuthorUserId(), users.get(meeting.getAuthorUserId()).getName(),
			meeting.getVersion(), attendees, decisions, actionItems, meeting.getCreatedAt(), meeting.getUpdatedAt());
	}

	private Map<Long, User> usersById(final Set<Long> userIds) {
		return userRepository.findAllById(userIds).stream()
			.collect(Collectors.toMap(User::getId, Function.identity(), (left, right) -> left, LinkedHashMap::new));
	}

	private static String normalizeKeyword(final String keyword) {
		return keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
	}

	private static String likePattern(final String normalizedKeyword) {
		final String escaped = normalizedKeyword.replace(LIKE_ESCAPE, LIKE_ESCAPE + LIKE_ESCAPE)
			.replace("%", LIKE_ESCAPE + "%").replace("_", LIKE_ESCAPE + "_");
		return "%" + escaped + "%";
	}

	private record PreparedMeeting(
		String title,
		List<AttendeeValue> attendees,
		List<String> decisions,
		List<ActionItemValue> actionItems
	) {
	}
}
