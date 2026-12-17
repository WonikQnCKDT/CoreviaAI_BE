package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActorAssignment;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberHistory;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.MemberChangeType;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectMemberActors;
import org.wonik.coreviaai_be.domain.project.policy.ProjectMemberPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectActorAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberHistoryRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberActorRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;
import org.wonik.coreviaai_be.domain.project.service.result.AssignedTaskSummary;
import org.wonik.coreviaai_be.domain.project.service.result.MemberHistoryResult;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectMemberResult;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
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
 * 프로젝트 멤버·역할 관리(FR-PRJ-04): 목록·초대·역할 변경(PM 추가·해제 포함)·제외·이력.
 * 변경은 PM만 할 수 있고 PM은 여러 명일 수 있다(3.3 권한 매트릭스, 복수 PM).
 * <p>
 * 변경마다 업무 이력(project_member_histories)과 감사 로그(audit_logs)를 같은 트랜잭션에 남긴다.
 * 이력은 프로젝트 화면에서 보는 업무 기록이고, 감사 로그는 1년 보관하는 관리자용 기록이라 둘 다 필요하다.
 * 관리자 PM 재지정은 ProjectPmService가 맡는다.
 */
@Service
@RequiredArgsConstructor
public class ProjectMemberService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate projectActionGate;
	private final ProjectMemberPolicy memberPolicy;
	private final ProjectActorAssignmentRepository actorAssignmentRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectMemberActorRepository memberActorRepository;
	private final ProjectMemberHistoryRepository historyRepository;
	private final ProjectPhaseRepository phaseRepository;
	private final UserRepository userRepository;
	private final WbsTaskRepository taskRepository;
	private final AuditLogger auditLogger;
	private final Clock clock;

	/** 멤버 목록(커서, id 오름차순 = 등록순). 공개 범위는 상세와 같다. */
	@Transactional(readOnly = true)
	public CursorPage<ProjectMemberResult> findMembers(
		final Long viewerId,
		final Long projectId,
		final CursorPageRequest page
	) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final CursorPage<ProjectMember> members = CursorPage.of(
			memberRepository.findPageByProjectId(projectId, page.cursorId(), page.fetchPageable()),
			page.size(),
			ProjectMember::getId
		);
		final Set<Long> userIds = members.items().stream().map(ProjectMember::getUserId).collect(Collectors.toSet());
		final Map<Long, String> userNames = userNamesOf(userIds);
		final Map<Long, Long> taskCounts = assignedTaskCounts(projectId, userIds);
		final Map<Long, List<ProjectActor>> actorsByMember = actorsOf(members.items());
		return members.map(member -> new ProjectMemberResult(
			member,
			userNames.get(member.getUserId()),
			taskCounts.getOrDefault(member.getUserId(), 0L),
			actorsByMember.get(member.getId())
		));
	}

	/** 멤버 이력(커서, id 내림차순 = 최신순). 공개 범위는 상세와 같다. */
	@Transactional(readOnly = true)
	public CursorPage<MemberHistoryResult> findHistories(
		final Long viewerId,
		final Long projectId,
		final CursorPageRequest page
	) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final CursorPage<ProjectMemberHistory> histories = CursorPage.of(
			historyRepository.findPageByProjectId(projectId, page.cursorId(), page.fetchPageable()),
			page.size(),
			ProjectMemberHistory::getId
		);
		final Set<Long> userIds = new HashSet<>();
		histories.items().forEach(history -> {
			userIds.add(history.getUserId());
			userIds.add(history.getChangedBy());
		});
		final Map<Long, String> userNames = userNamesOf(userIds);
		return histories.map(history -> new MemberHistoryResult(
			history,
			userNames.get(history.getUserId()),
			userNames.get(history.getChangedBy())
		));
	}

	/**
	 * 여러 명을 한 번에 초대한다. 이미 멤버인 사용자가 있으면 전체를 거부한다(일부만 반영하지 않음).
	 *
	 * @return 초대한 멤버(userId 순)
	 */
	@Transactional
	public List<ProjectMemberResult> invite(final AuditActor actor, final Long projectId, final List<InitialMember> members) {
		final Project project = accessPolicy.getManagedProject(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.MEMBER_MANAGE);
		final Set<Long> userIds = members.stream().map(InitialMember::userId).collect(Collectors.toSet());
		final List<Long> alreadyMembers = memberRepository.findAllByProjectIdAndUserIdIn(projectId, userIds).stream()
			.map(ProjectMember::getUserId)
			.toList();
		memberPolicy.validateInvite(assignedActorsOf(projectId), members, alreadyMembers);
		requireInvitableUsers(userIds);

		final Map<Long, Set<ProjectActor>> actorsByUserId = members.stream()
			.collect(Collectors.toMap(InitialMember::userId, member -> Set.copyOf(member.actors())));
		final List<ProjectMember> invited = saveNewMembers(members.stream()
			.sorted(Comparator.comparing(InitialMember::userId))
			.map(member -> ProjectMember.of(projectId, member.userId(), ProjectMemberActors.primaryOf(member.actors())))
			.toList());
		memberActorRepository.saveAll(actorRows(invited, actorsByUserId));
		historyRepository.saveAll(invited.stream()
			.map(member -> history(project, member.getUserId(), MemberChangeType.INVITED, null, member.getActor(),
				Set.of(), actorsByUserId.get(member.getUserId()), actor))
			.toList());

		// details 길이 제한(4000자) 안에 들도록 역할별 사용자 ID 목록으로 남긴다(최대 100명).
		final Map<ProjectActor, List<Long>> userIdsByActor = new TreeMap<>();
		invited.forEach(member ->
			userIdsByActor.computeIfAbsent(member.getActor(), key -> new ArrayList<>()).add(member.getUserId()));
		auditLogger.record(actor, AuditAction.PROJECT_MEMBER_INVITED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("userIdsByActor", userIdsByActor));

		final Map<Long, String> userNames = userNamesOf(userIds);
		return invited.stream()
			.map(member -> new ProjectMemberResult(member, userNames.get(member.getUserId()), 0L,
				sortedActors(actorsByUserId.get(member.getUserId()))))
			.toList();
	}

	/**
	 * 역할 변경. 다른 역할 → PM은 PM 추가, PM → 다른 역할은 PM 해제다(복수 PM, 최소 1명 유지).
	 * PM 구성이 바뀔 수 있어 프로젝트 행을 잠그고 판정한다. 같은 역할로 바꾸면 이력·감사 로그 없이 그대로 돌려준다.
	 */
	@Transactional
	public ProjectMemberResult changeRole(
		final AuditActor actor,
		final Long projectId,
		final Long userId,
		final Set<ProjectActor> newActors
	) {
		final Project project = accessPolicy.getManagedProjectForUpdate(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.MEMBER_MANAGE);
		final ProjectMember member = getMember(projectId, userId);
		final Set<ProjectActor> currentActors = Set.copyOf(currentActorsOf(member));
		if (currentActors.equals(newActors)) {
			return memberResult(member);
		}
		final boolean becomesPm = newActors.contains(ProjectActor.PM);
		final ProjectActor approver = gateApproverActorOf(projectId).orElse(null);
		memberPolicy.validateRoleChange(
			assignedActorsOf(projectId),
			currentActors,
			newActors,
			memberRepository.countByProjectIdAndActor(projectId, ProjectActor.PM),
			becomesPm && userRepository.findById(userId).map(User::isActive).orElse(false),
			approver,
			approver != null && hasOtherHolder(projectId, userId, approver)
		);
		final ProjectActor before = member.getActor();
		final ProjectActor after = ProjectMemberActors.primaryOf(newActors);
		member.changeActor(after);
		replaceActorRows(member, currentActors, newActors);
		final MemberChangeType changeType = changeTypeOf(currentActors.contains(ProjectActor.PM), becomesPm);
		historyRepository.save(history(project, userId, changeType, before, after, currentActors, newActors, actor));
		auditLogger.record(actor, auditActionOf(changeType), AuditTargetType.PROJECT, projectId,
			AuditChanges.create()
				.value("userId", userId)
				.change("actors", sortedActors(currentActors), sortedActors(newActors))
				.change("actor", before, after));
		return memberResult(member);
	}

	/** 게이트 승인자는 제외할 수 없고(먼저 승인자 변경), PM은 다른 PM이 남아 있을 때만 제외할 수 있다. */
	@Transactional
	public void remove(final AuditActor actor, final Long projectId, final Long userId) {
		final Project project = accessPolicy.getManagedProjectForUpdate(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.MEMBER_MANAGE);
		final ProjectMember member = getMember(projectId, userId);
		final ProjectActor approver = gateApproverActorOf(projectId).orElse(null);
		final boolean lastApproverHolder = approver != null
			&& currentActorsOf(member).contains(approver)
			&& !hasOtherHolder(projectId, userId, approver);
		memberPolicy.validateRemoval(
			member,
			lastApproverHolder,
			memberRepository.countByProjectIdAndActor(projectId, ProjectActor.PM)
		);
		final List<AssignedTaskSummary> assignedTasks = taskRepository
			.findAllByProjectIdAndAssigneeUserIdAndStatusNotOrderBySortOrderAscIdAsc(
				projectId, userId, WbsTaskStatus.DONE)
			.stream()
			.map(AssignedTaskSummary::from)
			.toList();
		if (!assignedTasks.isEmpty()) {
			throw new CustomException(ErrorCode.MEMBER_HAS_ASSIGNED_TASKS, assignedTasks);
		}
		final Set<ProjectActor> removedActors = Set.copyOf(currentActorsOf(member));
		historyRepository.save(history(project, userId, MemberChangeType.REMOVED, member.getActor(), null,
			removedActors, Set.of(), actor));
		memberActorRepository.deleteAll(memberActorRepository.findAllByProjectMemberIdIn(List.of(member.getId())));
		memberRepository.delete(member);
		auditLogger.record(actor, AuditAction.PROJECT_MEMBER_REMOVED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create().value("userId", userId).value("actor", member.getActor()));
	}

	private static MemberChangeType changeTypeOf(final boolean wasPm, final boolean becomesPm) {
		if (becomesPm && !wasPm) {
			return MemberChangeType.PM_ADDED;
		}
		if (wasPm && !becomesPm) {
			return MemberChangeType.PM_RELEASED;
		}
		return MemberChangeType.ROLE_CHANGED;
	}

	private static MemberChangeType changeTypeOf(final ProjectActor before, final ProjectActor after) {
		if (after == ProjectActor.PM) {
			return MemberChangeType.PM_ADDED;
		}
		if (before == ProjectActor.PM) {
			return MemberChangeType.PM_RELEASED;
		}
		return MemberChangeType.ROLE_CHANGED;
	}

	private static AuditAction auditActionOf(final MemberChangeType changeType) {
		return switch (changeType) {
			case PM_ADDED -> AuditAction.PROJECT_PM_ADDED;
			case PM_RELEASED -> AuditAction.PROJECT_PM_RELEASED;
			default -> AuditAction.PROJECT_MEMBER_ROLE_CHANGED;
		};
	}

	/**
	 * 멤버로 둘 수 있는 사용자인지: 활성 일반 사용자만. 경영진은 프로젝트에서 읽기 전용이라(3.1) 역할을 줄 수 없고,
	 * 시스템 관리자는 프로젝트 데이터에 접근할 수 없다. 다른 부서 사용자는 허용한다(현업 담당자 등).
	 * 생성 시 초대(FR-PRJ-01 ⑤)와 PM 재지정도 같은 기준을 쓴다.
	 */
	void requireInvitableUsers(final Collection<Long> userIds) {
		if (userIds.isEmpty()) {
			return;
		}
		final Set<Long> distinctIds = new HashSet<>(userIds);
		final List<User> users = userRepository.findAllById(distinctIds);
		final boolean allInvitable = users.size() == distinctIds.size()
			&& users.stream().allMatch(user -> user.isActive() && user.getSystemRole() == SystemRole.USER);
		if (!allInvitable) {
			throw new CustomException(ErrorCode.INVALID_PROJECT_MEMBER);
		}
	}

	ProjectMemberHistory history(
		final Project project,
		final Long userId,
		final MemberChangeType changeType,
		final ProjectActor before,
		final ProjectActor after,
		final AuditActor actor
	) {
		return ProjectMemberHistory.of(project.getId(), userId, changeType, before, after, actor.userId(), clock.instant());
	}

	ProjectMemberHistory history(
		final Project project,
		final Long userId,
		final MemberChangeType changeType,
		final ProjectActor before,
		final ProjectActor after,
		final Set<ProjectActor> beforeActors,
		final Set<ProjectActor> afterActors,
		final AuditActor actor
	) {
		return ProjectMemberHistory.withActors(
			project.getId(), userId, changeType, before, after, beforeActors, afterActors, actor.userId(), clock.instant());
	}

	Set<ProjectActor> assignedActorsOf(final Long projectId) {
		return actorAssignmentRepository.findAllByProjectIdOrderById(projectId).stream()
			.map(ProjectActorAssignment::getActor)
			.collect(Collectors.toSet());
	}

	/** 프로젝트의 게이트 승인 액터(단계마다 같은 값). 아직 지정하지 않았으면 빈 값이다. */
	Optional<ProjectActor> gateApproverActorOf(final Long projectId) {
		return phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).stream()
			.map(ProjectPhase::getGateApproverActor)
			.filter(Objects::nonNull)
			.findFirst();
	}

	/** 이 액터를 가진 멤버의 사용자 ID 집합. */
	Set<Long> userIdsHolding(final Long projectId, final ProjectActor actor) {
		final List<ProjectMember> members = memberRepository.findAllByProjectIdOrderById(projectId);
		final Map<Long, List<ProjectActor>> actorsByMemberId = actorsOf(members);
		return members.stream()
			.filter(member -> actorsByMemberId.get(member.getId()).contains(actor))
			.map(ProjectMember::getUserId)
			.collect(Collectors.toSet());
	}

	/** PM 액터를 가진 멤버 중 이 액터도 가진 멤버가 있는지(PM은 게이트 승인 액터를 가질 수 없다). */
	boolean pmMemberHolds(final Long projectId, final ProjectActor actor) {
		final List<ProjectMember> members = memberRepository.findAllByProjectIdOrderById(projectId);
		return actorsOf(members).values().stream()
			.anyMatch(actors -> actors.contains(ProjectActor.PM) && actors.contains(actor));
	}

	private boolean hasOtherHolder(final Long projectId, final Long userId, final ProjectActor actor) {
		return userIdsHolding(projectId, actor).stream().anyMatch(holder -> !holder.equals(userId));
	}

	Map<Long, String> userNamesOf(final Collection<Long> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		return userRepository.findAllById(userIds).stream()
			.collect(Collectors.toMap(User::getId, User::getName));
	}

	private Map<Long, Long> assignedTaskCounts(final Long projectId, final Set<Long> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		return taskRepository.countAssignedTasks(projectId, userIds).stream()
			.collect(Collectors.toMap(
				WbsTaskRepository.AssigneeTaskCount::getAssigneeUserId,
				WbsTaskRepository.AssigneeTaskCount::getTaskCount
			));
	}

	private Map<Long, List<ProjectActor>> actorsOf(final Collection<ProjectMember> members) {
		if (members.isEmpty()) {
			return Map.of();
		}
		final Map<Long, List<ProjectActor>> rows = memberActorRepository
			.findAllByProjectMemberIdIn(members.stream().map(ProjectMember::getId).toList())
			.stream()
			.collect(Collectors.groupingBy(
				ProjectMemberActor::getProjectMemberId,
				Collectors.mapping(ProjectMemberActor::getActor, Collectors.toList())));
		return members.stream().collect(Collectors.toMap(
			ProjectMember::getId,
			member -> sortedActors(rows.getOrDefault(member.getId(), List.of(member.getActor())))));
	}

	Set<ProjectActor> actorsOf(final ProjectMember member) {
		return Set.copyOf(currentActorsOf(member));
	}

	private List<ProjectActor> currentActorsOf(final ProjectMember member) {
		return actorsOf(List.of(member)).get(member.getId());
	}

	static List<ProjectActor> sortedActors(final Collection<ProjectActor> actors) {
		return actors.stream().sorted().toList();
	}

	static List<ProjectMemberActor> actorRows(
		final Collection<ProjectMember> savedMembers,
		final Map<Long, Set<ProjectActor>> actorsByUserId
	) {
		return savedMembers.stream()
			.flatMap(member -> actorsByUserId.get(member.getUserId()).stream()
				.map(actor -> ProjectMemberActor.of(member.getId(), actor)))
			.toList();
	}

	private void replaceActorRows(
		final ProjectMember member,
		final Set<ProjectActor> before,
		final Set<ProjectActor> after
	) {
		memberActorRepository.deleteAll(memberActorRepository.findAllByProjectMemberIdIn(List.of(member.getId())).stream()
			.filter(row -> !after.contains(row.getActor()))
			.toList());
		memberActorRepository.saveAll(after.stream()
			.filter(actor -> !before.contains(actor))
			.map(actor -> ProjectMemberActor.of(member.getId(), actor))
			.toList());
	}

	private ProjectMemberResult memberResult(final ProjectMember member) {
		final Long userId = member.getUserId();
		return new ProjectMemberResult(
			member,
			userNamesOf(Set.of(userId)).get(userId),
			taskRepository.countByProjectIdAndAssigneeUserId(member.getProjectId(), userId), sortedActors(currentActorsOf(member))
		);
	}

	private ProjectMember getMember(final Long projectId, final Long userId) {
		return memberRepository.findByProjectIdAndUserId(projectId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_MEMBER_NOT_FOUND));
	}

	/** 사전 확인과 저장 사이에 같은 사용자가 먼저 초대되면 UNIQUE(project_id, user_id) 위반을 중복 오류로 바꾼다. */
	private List<ProjectMember> saveNewMembers(final List<ProjectMember> members) {
		try {
			return memberRepository.saveAllAndFlush(members);
		} catch (final DataIntegrityViolationException e) {
			throw new CustomException(ErrorCode.ALREADY_PROJECT_MEMBER, e);
		}
	}
}
