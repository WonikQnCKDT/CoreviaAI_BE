package org.wonik.aiserver.llm;

import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 기능별 모델 범위(app.ai.governance.*). MVP는 설정 파일로 고정한다(NFR-09).
 * 알 수 없는 값은 사내 모델로 본다.
 *
 * @param externalModel  외부 모델 이름. 비어 있으면 외부로 지정해도 사내 모델을 쓴다
 * @param wbsDraft       WBS 초안 기능의 범위(INTERNAL 또는 EXTERNAL)
 * @param meetingSummary 회의록 정리 기능의 범위(INTERNAL 또는 EXTERNAL)
 */
@ConfigurationProperties(prefix = "app.ai.governance")
public record AiGovernanceProperties(
	@DefaultValue("") String externalModel,
	@DefaultValue("INTERNAL") String wbsDraft,
	@DefaultValue("INTERNAL") String meetingSummary
) {

	public static AiGovernanceProperties internalOnly() {
		return new AiGovernanceProperties("", "INTERNAL", "INTERNAL");
	}

	public static AiGovernanceProperties external(final String model) {
		return new AiGovernanceProperties(model, "EXTERNAL", "EXTERNAL");
	}

	public AiModelScope scope(final AiFeature feature) {
		final String raw = switch (feature) {
			case WBS_DRAFT -> wbsDraft;
			case MEETING_SUMMARY -> meetingSummary;
			case WORKLOG_SUMMARY, KB_ANSWER, NOTE_SUMMARY,
				 WEEKLY_REPORT, TASK_ELABORATION,
				 CHAT_CONTEXT_SUMMARY, CHAT_ASSISTANT, RISK_RESPONSE -> "INTERNAL";
		};
		if (raw == null || raw.isBlank()) {
			return AiModelScope.INTERNAL;
		}
		try {
			return AiModelScope.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (final IllegalArgumentException ex) {
			return AiModelScope.INTERNAL;
		}
	}
}
