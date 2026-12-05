package org.wonik.coreviaai_be.domain.admin.dto.request;

import java.time.LocalDate;
import java.util.Set;

import org.wonik.global.user.entity.UserAccountType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ChangeExternalAccountRequest(
	@NotNull UserAccountType accountType,
	LocalDate externalExpiresOn,
	Set<@Positive Long> externalProjectIds
) {
}
