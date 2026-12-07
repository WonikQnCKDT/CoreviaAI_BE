package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.ALL;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.NONE;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.OWN;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;

/**
 * 기본 IT 템플릿 행위 권한(요구사항 명세서 3.3)이 판정 규칙과 충돌하지 않는지 확인한다.
 * V39 백필 값과 같은 표를 쓰므로, 이 값을 바꾸면 마이그레이션도 함께 맞춰야 한다.
 */
class ProjectActionDefaultsTest {

	private static final Set<ProjectFeature> ALL_FEATURES = Set.of(ProjectFeature.values());

	private final ProjectActionPolicy policy = new ProjectActionPolicy();

	@Test
	@DisplayName("PM은 게이트 승인을 제외한 모든 행위가 ALL이다")
	void pmHasAllExceptReview() {
		for (final ProjectAction action : ProjectAction.values()) {
			final var expected = action == ProjectAction.DELIVERABLE_REVIEW ? NONE : ALL;
			assertThat(ProjectActionDefaults.scopeOf(ProjectActor.PM, action)).as(action.name()).isEqualTo(expected);
		}
	}

	@Test
	@DisplayName("PM 전용 행위는 PM만 ALL이고 나머지 액터는 NONE이다")
	void pmOnlyActionsBelongToPm() {
		for (final ProjectAction action : ProjectAction.values()) {
			if (!action.isPmOnly()) {
				continue;
			}
			for (final ProjectActor actor : ProjectActor.values()) {
				final var expected = actor == ProjectActor.PM ? ALL : NONE;
				assertThat(ProjectActionDefaults.scopeOf(actor, action)).as(actor + ":" + action).isEqualTo(expected);
			}
		}
	}

	@Test
	@DisplayName("개발자와 QA는 담당 작업 편집이 OWN이고, 현업 담당자는 작업 편집이 없다")
	void softwareRolesFollowOwnership() {
		assertThat(ProjectActionDefaults.scopeOf(ProjectActor.DEVELOPER, ProjectAction.TASK_EDIT)).isEqualTo(OWN);
		assertThat(ProjectActionDefaults.scopeOf(ProjectActor.QA, ProjectAction.TASK_EDIT)).isEqualTo(OWN);
		assertThat(ProjectActionDefaults.scopeOf(ProjectActor.BUSINESS_OWNER, ProjectAction.TASK_EDIT)).isEqualTo(NONE);
		assertThat(ProjectActionDefaults.scopeOf(ProjectActor.BUSINESS_OWNER, ProjectAction.DELIVERABLE_REVIEW))
			.isEqualTo(ALL);
		assertThat(ProjectActionDefaults.scopeOf(ProjectActor.DEVELOPER, ProjectAction.DELIVERABLE_REVIEW))
			.isEqualTo(NONE);
	}

	@Test
	@DisplayName("제조 부서 액터는 MVP에서 모든 행위가 NONE이다")
	void manufacturingActorsAreInactive() {
		for (final ProjectAction action : ProjectAction.values()) {
			assertThat(ProjectActionDefaults.scopeOf(ProjectActor.DEPT_STAFF, action)).isEqualTo(NONE);
			assertThat(ProjectActionDefaults.scopeOf(ProjectActor.CUSTOMER_LIAISON, action)).isEqualTo(NONE);
		}
	}

	@Test
	@DisplayName("기본값은 모든 설정 검증을 통과한다")
	void defaultsPassValidation() {
		for (final ProjectActor actor : ProjectActor.values()) {
			for (final ProjectAction action : ProjectAction.values()) {
				assertThatCode(() -> policy.validateChange(action, actor,
					ProjectActionDefaults.scopeOf(actor, action), ALL_FEATURES))
					.as(actor + ":" + action)
					.doesNotThrowAnyException();
			}
		}
	}
}
