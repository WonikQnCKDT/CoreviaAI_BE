package org.wonik.coreviaai_be.domain.project.policy;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

/**
 * 행위 권한 판정과 설정 검증(FR-PRJ-15 인수 기준).
 * <p>
 * 판정 순서는 NFR-05를 따르며 {@link #authorizeInOrder}가 한 곳에서 묶는다:
 * 시스템 역할 → 프로젝트 참여 → 기능 활성 → 액터 권한(ALL/OWN/NONE) → 소유 조건. 앞 단계에서 막히면 뒤는 보지 않고,
 * 어느 단계에서도 허용되지 않으면 거부한다(기본 거부). 업무 규칙은 호출하는 서비스가 판정한다.
 * <ul>
 *   <li>복수 액터: 사용자의 액터들 중 가장 넓은 권한을 쓴다(합집합).</li>
 *   <li>비활성 기능: 권한 행이 ALL이어도 차단한다.</li>
 *   <li>PM 필수 권한: PM 행은 ALL로 고정, PM 전용 행위는 다른 액터에게 NONE만 허용한다.</li>
 *   <li>산출물 승인은 PM이 가질 수 없다(자기 승인 금지).</li>
 * </ul>
 */
@Component
public class ProjectActionPolicy {

	/**
	 * 행위 하나의 판정 입력. 호출하는 서비스가 프로젝트·멤버·권한 행을 읽어 채운다.
	 *
	 * @param systemRole        요청 사용자의 시스템 역할. null이면 거부한다.
	 * @param participant       프로젝트 멤버 여부. 공개 범위로 볼 수 있어도 멤버가 아니면 행위를 할 수 없다.
	 * @param actors            사용자가 가진 액터들(복수 가능)
	 * @param action            판정할 행위
	 * @param enabledFeatures   프로젝트에서 켜진 기능
	 * @param scopesByActor     액터별 행위 권한 행. 없는 액터는 NONE이다.
	 * @param ownedByActor      대상 자원의 작성자·담당자 여부(OWN 판정에 쓴다)
	 */
	public record ActionRequest(
		SystemRole systemRole,
		boolean participant,
		Collection<ProjectActor> actors,
		ProjectAction action,
		Set<ProjectFeature> enabledFeatures,
		Map<ProjectActor, ProjectPermissionScope> scopesByActor,
		boolean ownedByActor
	) {
	}

	/**
	 * NFR-05 1~4단계(시스템 역할 → 프로젝트 참여 → 기능 활성 → 액터 권한)를 판정하고 최종 범위를 돌려준다.
	 * 통과하면 ALL 또는 OWN이다. OWN이면 호출자가 5단계 업무 규칙(담당·작성자 여부)을 이어서 확인한다.
	 * NONE이면 PROJECT_ACTION_FORBIDDEN, 기능이 꺼져 있으면 FEATURE_DISABLED를 던진다.
	 * 입력이 비어 있으면 어느 단계도 통과시키지 않고 거부한다(기본 거부).
	 */
	public ProjectPermissionScope authorizeScope(final ActionRequest request) {
		if (request.systemRole() == null
			|| request.actors() == null
			|| request.enabledFeatures() == null
			|| request.scopesByActor() == null) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		if (request.systemRole() == SystemRole.SYSTEM_ADMIN || request.systemRole() == SystemRole.EXECUTIVE) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		if (!request.participant()) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		if (!isFeatureEnabled(request.action(), request.enabledFeatures())) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		final ProjectPermissionScope scope = resolve(
			request.actors(), request.action(), request.enabledFeatures(), request.scopesByActor());
		if (scope == ProjectPermissionScope.NONE) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		return scope;
	}

	/**
	 * NFR-05 전 단계(1~5)를 한 번에 판정한다. OWN은 request.ownedByActor()가 true일 때만 통과한다.
	 */
	public void authorizeInOrder(final ActionRequest request) {
		final ProjectPermissionScope scope = authorizeScope(request);
		authorize(request.action(), request.enabledFeatures(), scope, request.ownedByActor());
	}

	/** 여러 액터의 권한을 합집합으로 합친다. 행이 없는 액터는 NONE이다. 기능이 꺼져 있으면 NONE이다. */
	public ProjectPermissionScope resolve(
		final Collection<ProjectActor> actors,
		final ProjectAction action,
		final Set<ProjectFeature> enabledFeatures,
		final Map<ProjectActor, ProjectPermissionScope> scopesByActor
	) {
		if (!isFeatureEnabled(action, enabledFeatures)) {
			return ProjectPermissionScope.NONE;
		}
		ProjectPermissionScope resolved = ProjectPermissionScope.NONE;
		for (final ProjectActor actor : actors) {
			final ProjectPermissionScope scope = scopesByActor.getOrDefault(actor, ProjectPermissionScope.NONE);
			if (scope.compareTo(resolved) > 0) {
				resolved = scope;
			}
		}
		return resolved;
	}

	/** 행위를 실행하기 전에 호출한다. 기능이 꺼져 있으면 FEATURE_DISABLED, 권한이 없으면 PROJECT_ACTION_FORBIDDEN이다. */
	public void authorize(
		final ProjectAction action,
		final Set<ProjectFeature> enabledFeatures,
		final ProjectPermissionScope resolvedScope,
		final boolean ownedByActor
	) {
		if (!isFeatureEnabled(action, enabledFeatures)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		if (resolvedScope == ProjectPermissionScope.ALL) {
			return;
		}
		if (resolvedScope == ProjectPermissionScope.OWN && ownedByActor) {
			return;
		}
		throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
	}

	/** PM이 설정하는 한 칸을 검증한다. 액터 지정 여부와 중복은 서비스가 본다. */
	public void validateChange(
		final ProjectAction action,
		final ProjectActor actor,
		final ProjectPermissionScope scope,
		final Set<ProjectFeature> enabledFeatures
	) {
		if (!isFeatureEnabled(action, enabledFeatures)) {
			throw new CustomException(ErrorCode.ACTION_FEATURE_DISABLED);
		}
		if (action.isPmRequired() && actor == ProjectActor.PM && scope != ProjectPermissionScope.ALL) {
			throw new CustomException(ErrorCode.PM_REQUIRED_PERMISSION_LOCKED);
		}
		if (action.isPmOnly() && actor != ProjectActor.PM && scope != ProjectPermissionScope.NONE) {
			throw new CustomException(ErrorCode.PM_ONLY_PERMISSION);
		}
		if (action == ProjectAction.DELIVERABLE_REVIEW && actor == ProjectActor.PM && scope != ProjectPermissionScope.NONE) {
			throw new CustomException(ErrorCode.PM_CANNOT_REVIEW_DELIVERABLE);
		}
	}

	private boolean isFeatureEnabled(final ProjectAction action, final Set<ProjectFeature> enabledFeatures) {
		return action.getFeature() == null || enabledFeatures.contains(action.getFeature());
	}
}
