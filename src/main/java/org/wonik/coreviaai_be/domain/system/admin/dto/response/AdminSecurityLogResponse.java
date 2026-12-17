package org.wonik.coreviaai_be.domain.system.admin.dto.response;

import java.time.Instant;

/** 관리자 보안·접속 로그 항목. 알림 본문과 변경 전후 세부값은 노출하지 않는다. */
public record AdminSecurityLogResponse(
	String source,
	Long id,
	Instant occurredAt,
	Long userId,
	String eventType,
	String summary,
	String ipAddress
) {
}
