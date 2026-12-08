package org.wonik.coreviaai_be.domain.project.policy;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.entity.ProjectActionPermission;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFeatureAssignment;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMemberActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.repository.ProjectActionPermissionRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberActorRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;

/**
 * 쓰기 요청의 행위 권한을 NFR-05 순서로 판정하는 단일 진입점. 요청 사용자·프로젝트 상태를 읽어
 * {@link ProjectActionPolicy#authorizeScope}에 넘긴다. 서비스는 이 결과로 행위를 허용하고,
 * 결과가 OWN이면 담당·작성자 여부를 업무 규칙으로 이어서 확인한다.
 */
@Component
@RequiredArgsConstructor
public class ProjectActionGate {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionPolicy actionPolicy;
	private final ProjectMemberRepository memberRepository;
	private final ProjectMemberActorRepository memberActorRepository;
	private final ProjectActionPermissionRepository permissionRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;

	/**
	 * 1~4단계를 판정해 최종 범위(ALL 또는 OWN)를 돌려준다. 막히면 PROJECT_ACTION_FORBIDDEN 또는 FEATURE_DISABLED.
	 * 프로젝트 행 잠금은 하지 않는다. 호출자가 판정 후 잠그고 업무 규칙을 확인한다.
	 */
	public ProjectPermissionScope require(final Long userId, final Long projectId, final ProjectAction action) {
		final SystemRole role = accessPolicy.getViewer(userId).getSystemRole();
		final Optional<ProjectMember> member = memberRepository.findByProjectIdAndUserId(projectId, userId);
		final List<ProjectActor> actors = member.map(this::actorsOf).orElse(List.of());
		final Set<ProjectFeature> features = featureRepository.findAllByProjectIdOrderById(projectId).stream()
			.map(ProjectFeatureAssignment::getFeature)
			.collect(Collectors.toSet());
		final Map<ProjectActor, ProjectPermissionScope> scopes = permissionRepository.findAllByProjectIdOrderById(projectId).stream()
			.filter(row -> row.getAction() == action)
			.collect(Collectors.toMap(ProjectActionPermission::getActor, ProjectActionPermission::getScope, (a, b) -> a));
		final ProjectPermissionScope scope = actionPolicy.authorizeScope(new ProjectActionPolicy.ActionRequest(
			role, member.isPresent(), actors, action, features, scopes, false));
		accessPolicy.requireWritable(accessPolicy.getVisibleProject(userId, projectId));
		return scope;
	}

	/** 멤버의 액터 집합(복수 액터 행 우선, 없으면 단일 액터 컬럼). 멤버가 아니면 빈 목록. */
	public List<ProjectActor> actorsOf(final Long userId, final Long projectId) {
		return memberRepository.findByProjectIdAndUserId(projectId, userId).map(this::actorsOf).orElse(List.of());
	}

	/** 복수 액터 행을 우선하고, 행이 없으면 기존 단일 액터 컬럼을 쓴다. */
	private List<ProjectActor> actorsOf(final ProjectMember member) {
		final List<ProjectActor> assigned = memberActorRepository.findAllByProjectMemberIdIn(List.of(member.getId())).stream()
			.map(ProjectMemberActor::getActor)
			.toList();
		if (!assigned.isEmpty()) {
			return assigned;
		}
		return member.getActor() == null ? List.of() : List.of(member.getActor());
	}
}
