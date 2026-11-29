package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiGovernancePropertiesTest {

	@Test
	@DisplayName("기능마다 설정한 범위를 따로 돌려준다")
	void scopeIsSeparatedByFeature() {
		final AiGovernanceProperties properties = new AiGovernanceProperties("model-x", "INTERNAL", "EXTERNAL");

		assertThat(properties.scope(AiFeature.WBS_DRAFT)).isEqualTo(AiModelScope.INTERNAL);
		assertThat(properties.scope(AiFeature.MEETING_SUMMARY)).isEqualTo(AiModelScope.EXTERNAL);
	}

	@Test
	@DisplayName("회의록 범위가 비었거나 알 수 없는 값이면 사내 모델로 본다")
	void blankOrUnknownMeetingScopeIsInternal() {
		assertThat(new AiGovernanceProperties("", "INTERNAL", "").scope(AiFeature.MEETING_SUMMARY))
			.isEqualTo(AiModelScope.INTERNAL);
		assertThat(new AiGovernanceProperties("", "INTERNAL", "???").scope(AiFeature.MEETING_SUMMARY))
			.isEqualTo(AiModelScope.INTERNAL);
	}

	@Test
	@DisplayName("internalOnly는 모든 기능을 사내 모델로, external은 모든 기능을 외부 모델로 둔다")
	void factoriesCoverEveryFeature() {
		for (final AiFeature feature : AiFeature.values()) {
			assertThat(AiGovernanceProperties.internalOnly().scope(feature)).isEqualTo(AiModelScope.INTERNAL);
			assertThat(AiGovernanceProperties.external("m").scope(feature)).isEqualTo(AiModelScope.EXTERNAL);
		}
	}
}
