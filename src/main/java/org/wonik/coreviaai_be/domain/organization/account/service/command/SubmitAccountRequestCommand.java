package org.wonik.coreviaai_be.domain.organization.account.service.command;

public record SubmitAccountRequestCommand(
	String loginId,
	String name,
	Long departmentId,
	String purpose
) {
}
