package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiFastModelPropertiesTest {

	@Test
	@DisplayName("경량 모델 목록에 있는 기능은 앞뒤 공백을 뺀 경량 모델을 쓴다")
	void listedFeatureUsesFastModel() {
		final AiFastModelProperties fastModel = new AiFastModelProperties(" model-haiku ", Set.of(AiFeature.KB_ANSWER));

		assertThat(fastModel.modelFor(AiFeature.KB_ANSWER, "model-sol")).isEqualTo("model-haiku");
	}

	@Test
	@DisplayName("경량 모델 이름이 비어 있거나 없으면 기본 모델을 쓴다")
	void blankNameFallsBackToDefault() {
		assertThat(new AiFastModelProperties("", Set.of(AiFeature.KB_ANSWER)).modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-sol");
		assertThat(new AiFastModelProperties(null, Set.of(AiFeature.KB_ANSWER)).modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-sol");
	}

	@Test
	@DisplayName("경량 모델 목록에 없는 기능은 기본 모델을 쓴다")
	void unlistedFeatureKeepsDefault() {
		final AiFastModelProperties fastModel = new AiFastModelProperties("model-haiku", Set.of(AiFeature.KB_ANSWER));

		assertThat(fastModel.modelFor(AiFeature.WBS_DRAFT, "model-sol")).isEqualTo("model-sol");
		assertThat(fastModel.modelFor(AiFeature.MEETING_SUMMARY, "model-sol")).isEqualTo("model-sol");
	}

	@Test
	@DisplayName("경량 모델 목록이 비어 있거나 없으면 모든 기능이 기본 모델을 쓴다")
	void emptyFeaturesKeepDefault() {
		assertThat(new AiFastModelProperties("model-haiku", Set.of()).modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-sol");
		assertThat(new AiFastModelProperties("model-haiku", null).modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-sol");
		assertThat(AiFastModelProperties.none().modelFor(AiFeature.KB_ANSWER, "model-sol"))
			.isEqualTo("model-sol");
	}

	@Test
	@DisplayName("기능이 없으면(null) 기본 모델을 쓴다")
	void nullFeatureKeepsDefault() {
		final AiFastModelProperties fastModel = new AiFastModelProperties("model-haiku", Set.of(AiFeature.KB_ANSWER));

		assertThat(fastModel.modelFor(null, "model-sol")).isEqualTo("model-sol");
	}
}

