package org.wonik.coreviaai_be.domain.system.admin.dto.request;

import java.util.Set;

import org.wonik.global.common.type.AdditionalRole;

import jakarta.validation.constraints.NotNull;

/** 추가 역할 전체 교체 요청. 빈 집합은 모든 추가 역할 해제를 뜻한다. */
public record ChangeAdditionalRolesRequest(
	@NotNull(message = "추가 역할을 확인해 주세요")
	Set<@NotNull(message = "추가 역할 값을 확인해 주세요") AdditionalRole> roles
) {
	public Set<AdditionalRole> copiedRoles() {
		return Set.copyOf(roles);
	}
}
