package org.wonik.coreviaai_be.domain.project.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.dto.response.FileMenuProjectResponse;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectActionPermissionRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberActorRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import lombok.RequiredArgsConstructor;

/**
 * 파일 메뉴에 보일 내 프로젝트 목록(SCRUM-206, Confluence 06-4 GET /api/me/file-projects).
 * 대상: 내가 멤버이고, 삭제·보관되지 않았고, FILE 기능이 켜졌고, 프로젝트 파일 API가 열람을 허용하는 프로젝트.
 * <ul>
 *   <li>시스템 관리자는 프로젝트 데이터에 접근할 수 없어 404다(요구사항 3.1). 보안 체인도 같은 경로를 막는다.</li>
 *   <li>pm은 프로젝트 파일 삭제 판정(ProjectAccessPolicy.isPm)과 같은 기준, canUpload는 FILE_UPLOAD 행위 권한 판정과 같은 기준이다.</li>
 *   <li>멤버·액터·권한 행은 프로젝트 수와 관계없이 한 번씩 읽는다(N+1 없음).
 *       일반 내부 사용자는 멤버이면 항상 열람 가능하므로 열람 판정을 생략하고, 경영진·외부 계정만 프로젝트별로 판정한다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class FileMenuProjectService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionPolicy actionPolicy;
	private final ProjectRepository projectRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectMemberActorRepository memberActorRepository;
	private final ProjectActionPermissionRepository permissionRepository;

	@Transactional(readOnly = true)
	public List<FileMenuProjectResponse> findMyFileProjects(final Long userId) {
		final User viewer = accessPolicy.getViewer(userId);
		if (viewer.getSystemRole() == SystemRole.SYSTEM_ADMIN) {
			throw new CustomException(ErrorCode.NOT_FOUND);
		}
		final List<Project> projects = projectRepository.findMemberProjectsWithFeature(userId, ProjectFeature.FILE).stream()
			.filter(project -> isPlainUser(viewer) || accessPolicy.isVisibleTo(viewer, project))
			.toList();
		if (projects.isEmpty()) {
			return List.of();
		}
		final List<Long> projectIds = projects.stream().map(Project::getId).toList();
		final Map<Long, ProjectMember> memberByProject = memberRepository.findAllByProjectIdInAndUserId(projectIds, userId).stream()
			.collect(Collectors.toMap(ProjectMember::getProjectId, Function.identity()));
		final Map<Long, List<ProjectActor>> assignedActors = assignedActors(memberByProject.values());
		final Map<Long, Map<ProjectActor, ProjectPermissionScope>> scopesByProject = uploadScopes(projectIds);
		final boolean uploadRole = viewer.getSystemRole() == SystemRole.USER;

		return projects.stream().map(project -> {
			final ProjectMember member = memberByProject.get(project.getId());
			final List<ProjectActor> actors = actorsOf(member, assignedActors);
			final boolean canUpload = uploadRole && actionPolicy.resolve(
				actors,
				ProjectAction.FILE_UPLOAD,
				Set.of(ProjectFeature.FILE),
				scopesByProject.getOrDefault(project.getId(), Map.of())
			) != ProjectPermissionScope.NONE;
			final boolean pm = member != null && member.getActor() == ProjectActor.PM;
			return new FileMenuProjectResponse(project.getId(), project.getCode(), project.getName(), pm, canUpload);
		}).toList();
	}

	private static boolean isPlainUser(final User viewer) {
		return viewer.getSystemRole() == SystemRole.USER && !viewer.isExternal();
	}

	/** 멤버 ID별 복수 액터 행. */
	private Map<Long, List<ProjectActor>> assignedActors(final Collection<ProjectMember> members) {
		final List<Long> memberIds = members.stream().map(ProjectMember::getId).toList();
		return memberActorRepository.findAllByProjectMemberIdIn(memberIds).stream()
			.collect(Collectors.groupingBy(
				ProjectMemberActor::getProjectMemberId,
				Collectors.mapping(ProjectMemberActor::getActor, Collectors.toList())
			));
	}

	/** ProjectActionGate와 같이 복수 액터 행을 우선하고, 없으면 단일 액터 컬럼을 쓴다. */
	private static List<ProjectActor> actorsOf(final ProjectMember member, final Map<Long, List<ProjectActor>> assignedActors) {
		if (member == null) {
			return List.of();
		}
		final List<ProjectActor> assigned = assignedActors.getOrDefault(member.getId(), List.of());
		if (!assigned.isEmpty()) {
			return assigned;
		}
		return member.getActor() == null ? List.of() : List.of(member.getActor());
	}

	/** 프로젝트별 액터 → FILE_UPLOAD 범위. */
	private Map<Long, Map<ProjectActor, ProjectPermissionScope>> uploadScopes(final List<Long> projectIds) {
		return permissionRepository.findAllByProjectIdInAndAction(projectIds, ProjectAction.FILE_UPLOAD).stream()
			.collect(Collectors.groupingBy(
				ProjectActionPermission::getProjectId,
				Collectors.toMap(ProjectActionPermission::getActor, ProjectActionPermission::getScope, (a, b) -> a)
			));
	}
}
