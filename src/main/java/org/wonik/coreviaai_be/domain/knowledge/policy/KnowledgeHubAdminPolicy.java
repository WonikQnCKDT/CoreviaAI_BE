package org.wonik.coreviaai_be.domain.knowledge.policy;

import org.springframework.stereotype.Component;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserAdditionalRoleRepository;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 지식 허브 승인·반려·해제 경계에서 공통으로 적용할 추가 역할 검사(FR-ADM-13, NFR-05). */
@Component
@RequiredArgsConstructor
public class KnowledgeHubAdminPolicy {

	private final UserRepository userRepository;
	private final UserAdditionalRoleRepository additionalRoleRepository;

	public void requireKnowledgeHubAdmin(final Long userId) {
		final User user = userRepository.findById(userId)
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED));
		if (!user.isActive()
			|| !additionalRoleRepository.existsByUserIdAndRole(userId, AdditionalRole.KNOWLEDGE_HUB_ADMIN)) {
			throw new CustomException(ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED);
		}
	}
}
