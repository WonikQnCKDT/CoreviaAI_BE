package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiGovernancePropertiesTest {

    @Test
    @DisplayName("기능마다 설정한 범위를 따로 돌려준다")
    void scopeIsSeparatedByFeature() {

        final AiGovernanceProperties properties =
                new AiGovernanceProperties(
                        "model-x", "INTERNAL", "EXTERNAL"
                );

        assertThat(
                properties.scope(AiFeature.WBS_DRAFT)
        ).isEqualTo(AiModelScope.INTERNAL);

        assertThat(
                properties.scope(AiFeature.MEETING_SUMMARY)
        ).isEqualTo(AiModelScope.EXTERNAL);
    }

    @Test
    @DisplayName("회의록 범위가 비었거나 알 수 없는 값이면 사내 모델로 본다")
    void blankOrUnknownMeetingScopeIsInternal() {

        assertThat(
                new AiGovernanceProperties("", "INTERNAL", "")
                        .scope(AiFeature.MEETING_SUMMARY)
        ).isEqualTo(AiModelScope.INTERNAL);

        assertThat(
                new AiGovernanceProperties("", "INTERNAL", "???")
                        .scope(AiFeature.MEETING_SUMMARY)
        ).isEqualTo(AiModelScope.INTERNAL);
    }

    @Test
    @DisplayName("internalOnly는 모든 기능을 사내 모델로 둔다")
    void internalOnlyCoversEveryFeature() {

        for (final AiFeature feature : AiFeature.values()) {

            assertThat(
                    AiGovernanceProperties.internalOnly()
                            .scope(feature)
            ).isEqualTo(AiModelScope.INTERNAL);
        }
    }

    @Test
    @DisplayName("external은 설정 가능한 기능만 외부 모델로 두고 사내 고정 기능은 유지한다")
    void externalCoversConfigurableFeaturesOnly() {

        for (final AiFeature feature : AiFeature.values()) {

            final boolean fixedInternal =
                    feature == AiFeature.WORKLOG_SUMMARY
                    || feature == AiFeature.KB_ANSWER
                    || feature == AiFeature.NOTE_SUMMARY
                    || feature == AiFeature.WEEKLY_REPORT
                    || feature == AiFeature.TASK_ELABORATION
                    || feature == AiFeature.CHAT_CONTEXT_SUMMARY
                    || feature == AiFeature.CHAT_ASSISTANT
                    || feature == AiFeature.RISK_RESPONSE;

            final AiModelScope expected = fixedInternal
                    ? AiModelScope.INTERNAL
                    : AiModelScope.EXTERNAL;

            assertThat(
                    AiGovernanceProperties.external("m")
                            .scope(feature)
            ).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("업무일지 요약은 외부 모델 설정과 무관하게 사내 모델로 고정한다(개인 업무일지)")
    void worklogSummaryStaysInternalEvenWhenExternal() {

        assertThat(
                AiGovernanceProperties.external("m")
                        .scope(AiFeature.WORKLOG_SUMMARY)
        ).isEqualTo(AiModelScope.INTERNAL);

        assertThat(
                new AiGovernanceProperties(
                        "m", "EXTERNAL", "EXTERNAL"
                ).scope(AiFeature.WORKLOG_SUMMARY)
        ).isEqualTo(AiModelScope.INTERNAL);
    }

    @Test
    @DisplayName("지식 허브 질문 응답은 사내 문서를 다루므로 외부 모델 설정과 무관하게 사내 모델로 고정한다")
    void kbAnswerStaysInternalEvenWhenExternal() {

        assertThat(
                AiGovernanceProperties.external("m")
                        .scope(AiFeature.KB_ANSWER)
        ).isEqualTo(AiModelScope.INTERNAL);

        assertThat(
                new AiGovernanceProperties(
                        "m", "EXTERNAL", "EXTERNAL"
                ).scope(AiFeature.KB_ANSWER)
        ).isEqualTo(AiModelScope.INTERNAL);
    }

    @Test
    @DisplayName("AI 리스크 대응 방안은 외부 모델 설정과 무관하게 사내 모델로 고정한다")
    void riskResponseStaysInternalEvenWhenExternal() {

        assertThat(
                AiGovernanceProperties.external("m")
                        .scope(AiFeature.RISK_RESPONSE)
        ).isEqualTo(AiModelScope.INTERNAL);

        assertThat(
                new AiGovernanceProperties(
                        "m", "EXTERNAL", "EXTERNAL"
                ).scope(AiFeature.RISK_RESPONSE)
        ).isEqualTo(AiModelScope.INTERNAL);
    }
}