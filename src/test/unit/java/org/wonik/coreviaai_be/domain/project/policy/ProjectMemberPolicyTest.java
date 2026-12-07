package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * FR-PRJ-04 멤버·역할·복수 PM 규칙 중 DB 없이 판정하는 것들(단위 테스트). HTTP·DB 흐름은 ProjectMemberApiIntegrationTest가 다룬다.
 * 프로젝트 지정 액터는 PM·현업 담당자·개발자(QA 미지정)로 둔다.
 */
class ProjectMemberPolicyTest {

	private static final long PROJECT = 10L;
	private static final long PM = 1L;
	private static final long DEVELOPER = 2L;
	private static final long OWNER = 3L;
	private static final Set<ProjectActor> ASSIGNED =
		Set.of(ProjectActor.PM, ProjectActor.BUSINESS_OWNER, ProjectActor.DEVELOPER);
	private static final ProjectActor APPROVER = ProjectActor.BUSINESS_OWNER;
	private static final Set<ProjectActor> BO = Set.of(ProjectActor.BUSINESS_OWNER);
	private static final Set<ProjectActor> DEV = Set.of(ProjectActor.DEVELOPER);
	private static final Set<ProjectActor> PM_ONLY = Set.of(ProjectActor.PM);
	private static final Set<ProjectActor> PM_AND_APPROVER = Set.of(ProjectActor.PM, ProjectActor.BUSINESS_OWNER);

	private final ProjectMemberPolicy policy = new ProjectMemberPolicy();

	private final ProjectMember pmMember = ProjectMember.of(PROJECT, PM, ProjectActor.PM);
	private final ProjectMember developerMember = ProjectMember.of(PROJECT, DEVELOPER, ProjectActor.DEVELOPER);

	@Test
	@DisplayName("초대: 지정 액터 중 PM이 아닌 역할만, 요청 안 중복과 기존 멤버는 거부한다")
	void invite() {
		assertThatCode(() -> policy.validateInvite(ASSIGNED, List.of(member(OWNER, ProjectActor.BUSINESS_OWNER)), List.of()))
			.doesNotThrowAnyException();

		assertError(() -> policy.validateInvite(ASSIGNED, List.of(member(OWNER, ProjectActor.PM)), List.of()),
			ErrorCode.PM_ROLE_NOT_INVITABLE);
		assertError(() -> policy.validateInvite(ASSIGNED, List.of(member(OWNER, ProjectActor.QA)), List.of()),
			ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
		assertError(() -> policy.validateInvite(ASSIGNED,
				List.of(member(OWNER, ProjectActor.DEVELOPER), member(OWNER, ProjectActor.BUSINESS_OWNER)), List.of()),
			ErrorCode.DUPLICATE_PROJECT_MEMBER);
		assertError(() -> policy.validateInvite(ASSIGNED, List.of(member(DEVELOPER, ProjectActor.DEVELOPER)), List.of(DEVELOPER)),
			ErrorCode.ALREADY_PROJECT_MEMBER);
	}

	@Nested
	@DisplayName("역할 변경")
	class RoleChange {

		@Test
		@DisplayName("일반 역할끼리는 지정 액터 안에서 바꿀 수 있고, 지정하지 않은 액터는 고를 수 없다")
		void ordinary() {
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, DEV, BO, 1, true, null, false))
				.doesNotThrowAnyException();
			assertError(() -> policy.validateRoleChange(ASSIGNED, DEV, Set.of(ProjectActor.QA), 1, true, null, false),
				ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
		}

		@Test
		@DisplayName("PM 추가: 활성 멤버만 되고, 승인 액터를 가진 멤버는 PM 액터를 더할 수 없다")
		void addPm() {
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, DEV, PM_ONLY, 1, true, APPROVER, false))
				.doesNotThrowAnyException();
			assertError(() -> policy.validateRoleChange(ASSIGNED, DEV, PM_ONLY, 1, false, APPROVER, false),
				ErrorCode.INVALID_PM_TARGET);
			assertError(() -> policy.validateRoleChange(ASSIGNED, BO, PM_AND_APPROVER, 1, true, APPROVER, true),
				ErrorCode.PM_TARGET_IS_GATE_APPROVER);
		}

		@Test
		@DisplayName("승인 액터를 내려놓으며 PM이 되는 것은 다른 보유자가 있으면 허용한다")
		void releaseApproverWhilePromoting() {
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, BO, PM_ONLY, 1, true, APPROVER, true))
				.doesNotThrowAnyException();
		}

		@Test
		@DisplayName("PM 보유자에게 승인 액터를 더하면 GATE_APPROVER_CANNOT_BE_PM")
		void pmGainsApprover() {
			assertError(() -> policy.validateRoleChange(ASSIGNED, PM_ONLY, PM_AND_APPROVER, 2, true, APPROVER, false),
				ErrorCode.GATE_APPROVER_CANNOT_BE_PM);
		}

		@Test
		@DisplayName("승인 액터의 마지막 보유자는 그 액터를 내려놓을 수 없고, 다른 보유자가 있으면 허용한다")
		void lastApproverHolder() {
			assertError(() -> policy.validateRoleChange(ASSIGNED, BO, DEV, 1, true, APPROVER, false),
				ErrorCode.GATE_APPROVER_NOT_REMOVABLE);
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, BO, DEV, 1, true, APPROVER, true))
				.doesNotThrowAnyException();
		}

		@Test
		@DisplayName("PM 해제: PM이 2명 이상이면 허용하고, 마지막 1명이면 LAST_PM_REQUIRED")
		void releasePm() {
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, PM_ONLY, DEV, 2, true, null, false))
				.doesNotThrowAnyException();
			assertError(() -> policy.validateRoleChange(ASSIGNED, PM_ONLY, DEV, 1, true, null, false),
				ErrorCode.LAST_PM_REQUIRED);
			assertError(() -> policy.validateRoleChange(ASSIGNED, PM_ONLY, DEV, 0, true, null, false),
				ErrorCode.LAST_PM_REQUIRED);
		}

		@Test
		@DisplayName("PM 해제 시에는 대상 활성 여부를 보지 않는다(비활성 PM도 해제 가능)")
		void releaseIgnoresTargetState() {
			assertThatCode(() -> policy.validateRoleChange(ASSIGNED, PM_ONLY, BO, 2, false, APPROVER, true))
				.doesNotThrowAnyException();
		}
	}

	@Nested
	@DisplayName("제외")
	class Removal {

		@Test
		@DisplayName("일반 멤버는 제외할 수 있고, 승인 액터의 마지막 보유자는 제외할 수 없다")
		void ordinary() {
			assertThatCode(() -> policy.validateRemoval(developerMember, false, 1)).doesNotThrowAnyException();
			assertError(() -> policy.validateRemoval(developerMember, true, 1), ErrorCode.GATE_APPROVER_NOT_REMOVABLE);
		}

		@Test
		@DisplayName("PM은 다른 PM이 남을 때만 제외할 수 있다")
		void pm() {
			assertThatCode(() -> policy.validateRemoval(pmMember, false, 2)).doesNotThrowAnyException();
			assertError(() -> policy.validateRemoval(pmMember, false, 1), ErrorCode.LAST_PM_REQUIRED);
		}
	}

	private static InitialMember member(final long userId, final ProjectActor actor) {
		return new InitialMember(userId, Set.of(actor));
	}

	private static void assertError(final ThrowingCallable call, final ErrorCode errorCode) {
		assertThatThrownBy(call)
			.isInstanceOf(CustomException.class)
			.satisfies(e -> assertThat(((CustomException)e).getErrorCode()).isEqualTo(errorCode));
	}
}
