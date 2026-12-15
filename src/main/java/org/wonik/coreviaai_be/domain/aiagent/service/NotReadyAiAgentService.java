package org.wonik.coreviaai_be.domain.aiagent.service;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentResult;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * AI Agent 실제 구현 전까지 쓰는 임시 구현(SCRUM-204). 챗봇이 {@link AiAgentService}를 주입받아 서버가 정상 기동되도록 둔다.
 * <p>
 * 인증 정보가 없으면 401(UNAUTHORIZED), 있으면 항상 503(AI_NOT_READY)을 던진다. 아무 데이터도 읽거나 바꾸지 않는다.
 * 실제 Agent 구현을 추가하는 PR에서 이 클래스를 지운다(구현이 둘이면 주입 대상이 모호해진다).
 */
@Service
public class NotReadyAiAgentService implements AiAgentService {

	@Override
	public AgentResult answer(final AuditActor actor, final AgentRequest request, final AgentProgressListener listener) {
		if (actor == null || actor.userId() == null) {
			throw new CustomException(ErrorCode.UNAUTHORIZED);
		}
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}
}
