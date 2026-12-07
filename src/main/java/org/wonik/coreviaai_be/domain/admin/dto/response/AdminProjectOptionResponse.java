package org.wonik.coreviaai_be.domain.admin.dto.response;

import org.wonik.coreviaai_be.domain.admin.service.result.AdminProjectOptionResult;

public record AdminProjectOptionResponse(Long id, String code, String name) {

	public static AdminProjectOptionResponse from(final AdminProjectOptionResult result) {
		return new AdminProjectOptionResponse(result.id(), result.code(), result.name());
	}
}
