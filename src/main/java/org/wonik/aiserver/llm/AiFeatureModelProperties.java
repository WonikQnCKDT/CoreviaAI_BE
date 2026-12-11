package org.wonik.aiserver.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 기능별 모델 지정(app.ai.models.*). MVP에서는 서버 설정 파일로 고정한다(NFR-09, 관리자 화면 FR-ADM-05는 후속).
 * 모든 모델은 같은 Wix AI 주소·키로 호출한다.
 * 초안 생성 기능은 기본 모델(app.ai.llm.model, sol)을 쓰고,
 * 빠른 응답이 필요한 질의응답은 경량 모델(Haiku)을 따로 지정한다.
 * 값이 비어 있으면 기본 모델을 쓴다.
 * 사내·외부 범위(NFR-09)는 AiGovernanceProperties가 정한다.
 *
 * @param kbAnswer 지식 허브 질문 응답(FR-KB-03) 모델
 */
@ConfigurationProperties(prefix = "app.ai.models")
public record AiFeatureModelProperties(@DefaultValue("") String kbAnswer) {

	/** 기능별 지정 없이 모두 기본 모델을 쓴다. */
	public static AiFeatureModelProperties none() {
		return new AiFeatureModelProperties("");
	}

	/** 기능에 지정된 모델이 있으면 그 이름을, 없으면 기본 모델을 돌려준다. */
	public String modelFor(final AiFeature feature, final String defaultModel) {
		final String override = feature == AiFeature.KB_ANSWER ? kbAnswer : null;
		return override == null || override.isBlank() ? defaultModel : override.strip();
	}
}
