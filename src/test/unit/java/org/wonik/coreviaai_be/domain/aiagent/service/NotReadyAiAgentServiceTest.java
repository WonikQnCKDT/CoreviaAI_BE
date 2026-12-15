package org.wonik.coreviaai_be.domain.aiagent.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.aiagent.service.command.AgentRequest;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class NotReadyAiAgentServiceTest {

	private final NotReadyAiAgentService service = new NotReadyAiAgentService();
	private final AgentRequest request = new AgentRequest(21L, "보안 규정 찾아줘", null, null, null,
		Instant.parse("2026-12-14T09:00:30Z"));

	@Test
	@DisplayName("로그인 정보가 없으면 401(UNAUTHORIZED)")
	void unauthorized() {
		assertThatThrownBy(() -> service.answer(null, request, AgentProgressListener.NONE))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.UNAUTHORIZED);
		assertThatThrownBy(() -> service.answer(new AuditActor(null, "127.0.0.1"), request, AgentProgressListener.NONE))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("실제 구현 전이라 로그인한 사용자에게는 항상 503(AI_NOT_READY)")
	void notReady() {
		assertThatThrownBy(() -> service.answer(new AuditActor(1L, "127.0.0.1"), request, AgentProgressListener.NONE))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.AI_NOT_READY);
	}
}

