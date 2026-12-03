package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.ALL;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.NONE;
import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.OWN;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * FR-PRJ-15 행위 권한 판정과 설정 검증을 DB 없이 확인한다. HTTP·DB 흐름은 ProjectActionPermissionApiIntegrationTest가 다룬다.
 */
class ProjectActionPolicyTest {

	private static final Set<ProjectFeature> ALL_FEATURES = Set.of(ProjectFeature.values());
	private static final Set<ProjectFeature> WITHOUT_WBS = Set.of(ProjectFeature.KANBAN, ProjectFeature.DELIVERABLE);

	private final ProjectActionPolicy policy = new ProjectActionPolicy();

	@Nested
	@DisplayName("복수 액터는 합집합으로 판정한다")
	class Resolve {

		@Test
		@DisplayName("여러 액터 중 가장 넓은 권한을 쓴다")
		void unionPicksWidestScope() {
			final Map<ProjectActor, ProjectPermissionScope> scopes =
				Map.of(ProjectActor.DEVELOPER, OWN, ProjectActor.QA, ALL);

			assertThat(policy.resolve(List.of(ProjectActor.DEVELOPER, ProjectActor.QA),
				ProjectAction.TASK_EDIT, ALL_FEATURES, scopes)).isEqualTo(ALL);
		}

		@Test
		@DisplayName("OWN과 NONE이 합쳐지면 OWN이다")
		void ownBeatsNone() {
			final Map<ProjectActor, ProjectPermissionScope> scopes =
				Map.of(ProjectActor.DEVELOPER, OWN, ProjectActor.QA, NONE);

			assertThat(policy.resolve(List.of(ProjectActor.DEVELOPER, ProjectActor.QA),
				ProjectAction.TASK_EDIT, ALL_FEATURES, scopes)).isEqualTo(OWN);
		}

		@Test
		@DisplayName("행이 없는 액터와 빈 액터 목록은 NONE이다(기본 거부)")
		void missingRowsDenyByDefault() {
			final Map<ProjectActor, ProjectPermissionScope> scopes = Map.of(ProjectActor.DEVELOPER, ALL);

			assertThat(policy.resolve(List.of(), ProjectAction.TASK_EDIT, ALL_FEATURES, scopes)).isEqualTo(NONE);
			assertThat(policy.resolve(List.of(ProjectActor.QA), ProjectAction.TASK_EDIT, ALL_FEATURES, scopes))
				.isEqualTo(NONE);
		}

		@Test
		@DisplayName("비활성 기능의 행위는 권한이 ALL이어도 NONE이다")
		void disabledFeatureBlocksEvenAll() {
			final Map<ProjectActor, ProjectPermissionScope> scopes = Map.of(ProjectActor.DEVELOPER, ALL);

			assertThat(policy.resolve(List.of(ProjectActor.DEVELOPER), ProjectAction.TASK_EDIT, WITHOUT_WBS, scopes))
				.isEqualTo(NONE);
		}

		@Test
		@DisplayName("기능과 무관한 프로젝트 공통 행위는 기능 목록과 관계없이 판정한다")
		void coreActionIgnoresFeatures() {
			final Map<ProjectActor, ProjectPermissionScope> scopes = Map.of(ProjectActor.PM, ALL);

			assertThat(policy.resolve(List.of(ProjectActor.PM), ProjectAction.PERMISSION_MANAGE, Set.of(), scopes))
				.isEqualTo(ALL);
		}
	}

	@Nested
	@DisplayName("행위 실행 전 판정은 기능 활성 → 권한 → 소유 조건 순서로 막는다")
	class Authorize {

		@Test
		@DisplayName("ALL이면 통과하고, OWN은 작성자일 때만 통과한다")
		void allowsAllAndOwnedOwn() {
			assertThatCode(() -> policy.authorize(ProjectAction.TASK_EDIT, ALL_FEATURES, ALL, false))
				.doesNotThrowAnyException();
			assertThatCode(() -> policy.authorize(ProjectAction.TASK_EDIT, ALL_FEATURES, OWN, true))
				.doesNotThrowAnyException();
		}

		@Test
		@DisplayName("OWN인데 작성자가 아니거나 NONE이면 PROJECT_ACTION_FORBIDDEN이다")
		void forbiddenWhenNotOwnerOrNone() {
			assertThatError(() -> policy.authorize(ProjectAction.TASK_EDIT, ALL_FEATURES, OWN, false),
				ErrorCode.PROJECT_ACTION_FORBIDDEN);
			assertThatError(() -> policy.authorize(ProjectAction.TASK_EDIT, ALL_FEATURES, NONE, true),
				ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}

		@Test
		@DisplayName("권한과 무관하게 기능이 꺼져 있으면 FEATURE_DISABLED이다")
		void disabledFeatureIsReportedFirst() {
			assertThatError(() -> policy.authorize(ProjectAction.TASK_EDIT, WITHOUT_WBS, ALL, true),
				ErrorCode.FEATURE_DISABLED);
		}
	}

	@Nested
	@DisplayName("PM 필수 권한과 설정 규칙을 검증한다")
	class ValidateChange {

		@Test
		@DisplayName("PM 필수 권한은 PM에게서 낮출 수 없다")
		void pmRequiredCannotBeLowered() {
			assertThatError(() -> policy.validateChange(ProjectAction.WBS_EDIT, ProjectActor.PM, OWN, ALL_FEATURES),
				ErrorCode.PM_REQUIRED_PERMISSION_LOCKED);
			assertThatCode(() -> policy.validateChange(ProjectAction.WBS_EDIT, ProjectActor.PM, ALL, ALL_FEATURES))
				.doesNotThrowAnyException();
		}

		@Test
		@DisplayName("PM 전용 행위는 PM 외 액터에게 NONE 외의 권한을 줄 수 없다")
		void pmOnlyCannotGoToOthers() {
			assertThatError(() -> policy.validateChange(ProjectAction.PERMISSION_MANAGE, ProjectActor.DEVELOPER, ALL,
				ALL_FEATURES), ErrorCode.PM_ONLY_PERMISSION);
			assertThatCode(() -> policy.validateChange(ProjectAction.PERMISSION_MANAGE, ProjectActor.DEVELOPER, NONE,
				ALL_FEATURES)).doesNotThrowAnyException();
		}

		@Test
		@DisplayName("PM은 산출물 승인 권한을 가질 수 없다(자기 승인 금지)")
		void pmCannotReviewDeliverable() {
			assertThatError(() -> policy.validateChange(ProjectAction.DELIVERABLE_REVIEW, ProjectActor.PM, ALL,
				ALL_FEATURES), ErrorCode.PM_CANNOT_REVIEW_DELIVERABLE);
			assertThatCode(() -> policy.validateChange(ProjectAction.DELIVERABLE_REVIEW, ProjectActor.PM, NONE,
				ALL_FEATURES)).doesNotThrowAnyException();
		}

		@Test
		@DisplayName("비활성 기능의 행위는 설정할 수 없다")
		void disabledFeatureCannotBeConfigured() {
			assertThatError(() -> policy.validateChange(ProjectAction.TASK_EDIT, ProjectActor.DEVELOPER, ALL, WITHOUT_WBS),
				ErrorCode.ACTION_FEATURE_DISABLED);
		}

		@Test
		@DisplayName("일반 행위는 액터와 범위를 자유롭게 설정할 수 있다")
		void ordinaryActionAcceptsAnyScope() {
			assertThatCode(() -> policy.validateChange(ProjectAction.FILE_UPLOAD, ProjectActor.BUSINESS_OWNER, OWN,
				ALL_FEATURES)).doesNotThrowAnyException();
		}
	}

	private static void assertThatError(final ThrowingCallable callable, final ErrorCode expected) {
		assertThatThrownBy(callable).isInstanceOfSatisfying(CustomException.class,
			ex -> assertThat(ex.getErrorCode()).isEqualTo(expected));
	}
}
