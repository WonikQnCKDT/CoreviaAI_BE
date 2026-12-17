package org.wonik.coreviaai_be.domain.system.admin.service;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** Opaque keyset cursor for the stable security-log order (occurredAt DESC, source ASC, id DESC). */
record AdminSecurityLogCursor(Instant occurredAt, Source source, long id) {
	private static final String VERSION = "v1";
	private static final int MAX_LENGTH = 256;

	enum Source { AUDIT, LOGIN, NOTIFICATION }

	static AdminSecurityLogCursor decode(final String cursor) {
		if (cursor == null || cursor.isBlank()) {
			return null;
		}
		if (cursor.length() > MAX_LENGTH) {
			throw invalidCursor();
		}
		try {
			final String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
			final String[] parts = decoded.split("\\|", -1);
			if (parts.length != 4 || !VERSION.equals(parts[0])) {
				throw invalidCursor();
			}
			final Instant occurredAt = Instant.parse(parts[1]);
			final Source source = Source.valueOf(parts[2]);
			final long id = Long.parseLong(parts[3]);
			if (id <= 0) {
				throw invalidCursor();
			}
			return new AdminSecurityLogCursor(occurredAt, source, id);
		} catch (final IllegalArgumentException | DateTimeException exception) {
			throw invalidCursor();
		}
	}

	String encode() {
		final String value = VERSION + "|" + occurredAt + "|" + source.name() + "|" + id;
		return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private static CustomException invalidCursor() {
		return new CustomException(ErrorCode.INVALID_CURSOR);
	}
}
