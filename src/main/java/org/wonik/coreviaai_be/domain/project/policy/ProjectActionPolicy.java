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

/**
 * 행위 권한 판정과 설정 검증(FR-PRJ-15 인수 기준). 판정 순서는 NFR-05를 따른다: 기능 활성 → 액터 권한 → 소유 조건.
 * <ul>
 *   <li>복수 액터: 사용자의 액터들 중 가장 넓은 권한을 쓴다(합집합).</li>
 *   <li>비활성 기능: 권한 행이 ALL이어도 차단한다.</li>
 *   <li>PM 필수 권한: PM 행은 ALL로 고정, PM 전용 행위는 다른 액터에게 NONE만 허용한다.</li>
 *   <li>산출물 승인은 PM이 가질 수 없다(자기 승인 금지).</li>
 * </ul>
 */
@Component
public class ProjectActionPolicy {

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
