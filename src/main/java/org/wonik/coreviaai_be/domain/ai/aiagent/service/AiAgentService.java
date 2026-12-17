package org.wonik.coreviaai_be.domain.ai.aiagent.service;

import org.wonik.coreviaai_be.domain.ai.aiagent.service.command.AgentRequest;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.global.audit.AuditActor;

/**
 * 챗봇(SCRUM-203)이 부르는 AI Agent 창구(SCRUM-204). 챗봇과 Agent가 만나는 곳은 이 메서드 하나다.
 * <p>
 * 역할 나눔
 * <ul>
 *   <li>Agent: 질문 재구성·의도 분석, 자료 검색(KB·노트·파일 의미 검색, 일정·업무 조회), 기존 AI 기능 도구 실행,
 *       최종 답변 생성, 출처 확인, 자료별 접근 권한 확인, Tool 실행 제한(라운드·횟수·결과 크기·반복 차단).</li>
 *   <li>챗봇: 인증·세션 소유권 확인, 대화 저장·압축, deadline 정하기, SSE 전송, 저장 제안 승인 대기와 실제 저장,
 *       같은 세션 동시 요청 제한, 요청 ID 중복 처리.</li>
 * </ul>
 * Agent는 챗봇 세션·메시지 테이블과 SSE·Redis에 직접 접근하지 않고, 데이터를 바꾸지 않는다(저장은 제안만).
 * 일시 오류 재시도는 공통 LLM 클라이언트에서만 하며 Agent와 챗봇이 따로 반복 재시도하지 않는다.
 */
public interface AiAgentService {

	/**
	 * 질문에 답한다. 진행 단계는 listener로 알리고, 최종 결과는 반환값으로 한 번만 돌려준다.
	 * SSE 연결이 끊겨도 listener가 취소를 알리지 않는 한 deadline까지 끝까지 처리한다.
	 *
	 * @param actor    로그인한 질문자. 인증 정보에서 얻은 값이어야 하며 요청 본문의 사용자 ID를 쓰지 않는다
	 * @param request  질문·대화 맥락·deadline
	 * @param listener 진행 상태를 받을 통로. 필요 없으면 {@link AgentProgressListener#NONE}
	 * @return 처리 결과. 근거 없음·저장 제안·지원 불가도 정상 결과로 돌려준다
	 * @throws org.wonik.global.common.exception.CustomException 인증 정보 없음 401 UNAUTHORIZED,
	 *         준비 안 됨 503 AI_NOT_READY, deadline 초과·취소 504 AI_TIMEOUT, 생성 결과 이상 502 AI_GENERATION_FAILED
	 */
	AgentResult answer(AuditActor actor, AgentRequest request, AgentProgressListener listener);
}

