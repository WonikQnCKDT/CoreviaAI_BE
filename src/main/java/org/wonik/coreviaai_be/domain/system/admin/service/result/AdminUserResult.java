package org.wonik.coreviaai_be.domain.system.admin.service.result;

import java.util.Set;
import java.util.List;

import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.user.entity.User;

/**
 * 관리자 사용자 조회·변경 결과.
 *
 * @param departmentName 소속 부서 이름. 부서가 없으면 null
 */
public record AdminUserResult(User user, String departmentName, Set<AdditionalRole> additionalRoles, List<Long> externalProjectIds) {
	public AdminUserResult(final User user, final String departmentName, final Set<AdditionalRole> additionalRoles) {
		this(user, departmentName, additionalRoles, List.of());
	}
}
