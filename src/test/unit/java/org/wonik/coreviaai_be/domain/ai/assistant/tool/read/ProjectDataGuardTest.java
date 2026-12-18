package org.wonik.coreviaai_be.domain.ai.assistant.tool.read;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

class ProjectDataGuardTest {

	private static final Long USER_ID = 4L;

	private final ProjectAccessPolicy accessPolicy = mock(ProjectAccessPolicy.class);
	private final ProjectDataGuard guard = new ProjectDataGuard(accessPolicy);

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource({
		"USER, true",
		"EXECUTIVE, true",
		"SYSTEM_ADMIN, false"
	})
	@DisplayName("프로젝트 API와 같이 USER·EXECUTIVE만 프로젝트 데이터를 읽을 수 있고 시스템 관리자는 막는다")
	void followsProjectApiRoles(final SystemRole role, final boolean expected) {
		when(accessPolicy.getViewer(USER_ID)).thenReturn(User.create("tester", "테스터", role));

		assertThat(guard.canReadProjects(USER_ID)).isEqualTo(expected);
	}

	@Test
	@DisplayName("사용자가 없으면 서비스 예외를 그대로 던진다")
	void propagatesMissingUser() {
		when(accessPolicy.getViewer(USER_ID)).thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));

		assertThatThrownBy(() -> guard.canReadProjects(USER_ID)).isInstanceOf(CustomException.class);
	}
}
