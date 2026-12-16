package org.wonik.aiserver.llm;

import java.util.Map;

import org.wonik.aiserver.llm.tool.LlmCompletion;
import org.wonik.aiserver.llm.tool.LlmCompletionRequest;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * LLM에 지시문을 보내고 답을 받는 약속.
 * 기능(WBS, 업무일지 등)은 이 약속만 알고, 실제 통신 방식은 모른다.
 * 그래야 호출 방식이 바뀌어도 기능 코드를 고치지 않고, 테스트에서 가짜로 바꿔 끼울 수 있다.
 */
public interface LlmClient {

	/**
	 * 지시문을 보내고 LLM이 만든 글자 답을 돌려준다.
	 *
	 * @param systemPrompt LLM의 역할과 규칙을 알려 주는 지시문
	 * @param userPrompt   실제로 처리할 내용
	 * @return LLM이 만든 텍스트(JSON 해석은 호출한 쪽이 한다)
	 * @throws org.wonik.global.common.exception.CustomException
	 *         준비 안 됨·연결 실패 503, 시간 초과 504, 응답 형식 이상 502
	 */
	String chat(String systemPrompt, String userPrompt);

	/**
	 * 기능별 모델 정책을 적용해 호출한다. 구현이 없으면 기능 구분 없이 {@link #chat(String, String)}로 보낸다.
	 */
	default String chat(AiFeature feature, String systemPrompt, String userPrompt) {
		return chat(systemPrompt, userPrompt);
	}

	/**
	 * JSON 스키마를 함께 보낸다. 기본 구현은 스키마를 무시하고 {@link #chat(AiFeature, String, String)}만 호출한다.
	 * 스키마가 없을 때의 요청 본문은 바꾸지 않는다.
	 */
	default String chat(AiFeature feature, String systemPrompt, String userPrompt, Map<String, Object> jsonSchema) {
		return chat(feature, systemPrompt, userPrompt);
	}

	/**
	 * 도구를 고를 수 있는 스트리밍 호출. 기본 구현은 준비되지 않은 상태(503)로 본다.
	 * 글자 답만 필요한 기존 기능은 {@link #chat(AiFeature, String, String)}를 그대로 쓴다.
	 */
	default LlmCompletion complete(LlmCompletionRequest request) {
		throw new CustomException(ErrorCode.AI_NOT_READY);
	}
}
