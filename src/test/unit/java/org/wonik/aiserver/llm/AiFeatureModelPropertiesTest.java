package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiFeatureModelPropertiesTest {

	@Test
	@DisplayName("질의응답 모델이 지정되면 앞뒤 공백을 빼고 그 모델을 쓴다")
	void kbAnswerUsesOverride() {
		assertThat(new AiFeatureModelProperties(" model-haiku ").modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-haiku");
	}

	@Test
	@DisplayName("질의응답 모델이 비어 있거나 없으면 기본 모델을 쓴다")
	void blankFallsBackToDefault() {
		assertThat(new AiFeatureModelProperties("").modelFor(AiFeature.KB_ANSWER, "model-sol")).isEqualTo("model-sol");
		assertThat(new AiFeatureModelProperties(null).modelFor(AiFeature.KB_ANSWER, "model-sol")).isEqualTo("model-sol");
	}

	@Test
	@DisplayName("초안 생성 기능은 질의응답 지정과 상관없이 기본 모델을 쓴다")
	void draftFeaturesKeepDefault() {
		final AiFeatureModelProperties models = new AiFeatureModelProperties("model-haiku");
		assertThat(models.modelFor(AiFeature.WBS_DRAFT, "model-sol")).isEqualTo("model-sol");
		assertThat(models.modelFor(AiFeature.MEETING_SUMMARY, "model-sol")).isEqualTo("model-sol");
	}
}