package org.wonik.coreviaai_be.domain.organization.account.service.command;

public record RejectAccountRequestCommand(long version, String rejectReason) {
}
