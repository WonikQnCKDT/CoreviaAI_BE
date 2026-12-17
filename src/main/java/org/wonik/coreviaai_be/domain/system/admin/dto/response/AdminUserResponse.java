package org.wonik.coreviaai_be.domain.system.admin.dto.response;

import java.time.Instant;
import java.util.Set;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.system.admin.service.result.AdminUserResult;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.entity.UserStatus;
import org.wonik.global.user.entity.UserAccountType;

/**
 * 관리자 사용자 목록·상세 응답 항목.
 *
 * @param departmentName 소속 부서 이름. 부서가 없으면 null
 */
public record AdminUserResponse(
	Long id,
	String loginId,
	String name,
	SystemRole systemRole,
	Set<AdditionalRole> additionalRoles,
	UserStatus status,
	Long departmentId,
	String departmentName,
	String jobTitle,
	Instant lastLoginAt,
	Instant createdAt,
	Instant updatedAt,
	UserAccountType accountType,
	LocalDate externalExpiresOn,
	List<Long> externalProjectIds
) {

	public static AdminUserResponse from(final AdminUserResult result) {
		final User user = result.user();
		return new AdminUserResponse(
			user.getId(),
			user.getLoginId(),
			user.getName(),
			user.getSystemRole(),
			result.additionalRoles(),
			user.getStatus(),
			user.getDepartmentId(),
			result.departmentName(),
			user.getJobTitle(),
			user.getLastLoginAt(),
			user.getCreatedAt(),
			user.getUpdatedAt(),
			user.getAccountType(),
			user.getExternalExpiresOn(),
			result.externalProjectIds()
		);
	}
}
