package org.wonik.aiserver.llm;

import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 빠른 응답용 경량 모델 설정(app.ai.fast-model.*). MVP에서는 서버 설정 파일로 고정한다(NFR-09, 관리자 화면 FR-ADM-05는 후속).
 * 기본 모델(app.ai.llm.model)과 같은 Wix AI 주소·키로 호출한다.
 * 어떤 기능이 경량 모델을 쓸지는 features 목록으로 정하므로, 기능이 늘어도 설정만 바꾸면 된다.
 * 모델 이름이 비어 있거나 목록에 없는 기능은 기본 모델을 쓴다.
 * 사내·외부 범위(NFR-09)는 AiGovernanceProperties가 정한다.
 *
 * @param name     경량 모델 이름. 비어 있으면 모든 기능이 기본 모델을 쓴다
 * @param features 경량 모델을 쓸 기능 목록
 */
@ConfigurationProperties(prefix = "app.ai.fast-model")
public record AiFastModelProperties(@DefaultValue("") String name, @DefaultValue Set<AiFeature> features) {

	public AiFastModelProperties {
		features = features == null ? Set.of() : Set.copyOf(features);
	}

	/** 경량 모델 지정 없이 모든 기능이 기본 모델을 쓴다. */
	public static AiFastModelProperties none() {
		return new AiFastModelProperties("", Set.of());
	}

	/** 기능이 경량 모델 목록에 있고 모델 이름이 있으면 경량 모델을, 아니면 기본 모델을 돌려준다. */
	public String modelFor(final AiFeature feature, final String defaultModel) {
		if (feature == null || name == null || name.isBlank() || !features.contains(feature)) {
			return defaultModel;
		}
		return name.strip();
	}
}
