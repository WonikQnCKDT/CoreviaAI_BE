package org.wonik.coreviaai_be.domain.knowledge.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserAdditionalRoleRepository;
import org.wonik.global.user.repository.UserRepository;

class KnowledgeHubAdminPolicyTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final UserAdditionalRoleRepository roleRepository = mock(UserAdditionalRoleRepository.class);
	private final KnowledgeHubAdminPolicy policy = new KnowledgeHubAdminPolicy(userRepository, roleRepository);

	@Test
	void systemAdministratorWithoutAdditionalRoleCannotApprove() {
		final User user = User.create("admin", "관리자", SystemRole.SYSTEM_ADMIN);
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> policy.requireKnowledgeHubAdmin(1L))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> org.assertj.core.api.Assertions.assertThat(exception.getErrorCode())
					.isEqualTo(ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED));
	}

	@Test
	void additionalRoleWorksAlongsideExistingSystemRole() {
		final User user = User.create("user", "사용자", SystemRole.USER);
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(roleRepository.existsByUserIdAndRole(1L, AdditionalRole.KNOWLEDGE_HUB_ADMIN)).thenReturn(true);

		assertThatCode(() -> policy.requireKnowledgeHubAdmin(1L)).doesNotThrowAnyException();
	}

	@Test
	void inactiveAdditionalRoleHolderCannotApprove() {
		final User user = User.create("user", "사용자", SystemRole.USER);
		user.deactivate();
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> policy.requireKnowledgeHubAdmin(1L))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> org.assertj.core.api.Assertions.assertThat(exception.getErrorCode())
					.isEqualTo(ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED));
	}
}
