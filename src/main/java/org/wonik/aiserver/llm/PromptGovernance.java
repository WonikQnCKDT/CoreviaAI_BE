package org.wonik.aiserver.llm;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.masking.SensitiveValueMasker;

/**
 * LLM에 보내기 전에 비밀값을 가리고, 외부 모델에는 소스 본문 대신 메타데이터만 남긴다(NFR-09).
 * 외부 모델 이름이 없으면 사내 모델을 쓴다.
 */
public final class PromptGovernance {

	private final AiGovernanceProperties properties;

	public PromptGovernance(final AiGovernanceProperties properties) {
		this.properties = properties;
	}

	public PreparedPrompt prepare(
		final AiFeature feature,
		final String internalModel,
		final String systemPrompt,
		final String userPrompt
	) {
		AiModelScope scope = properties.scope(feature);
		String model = internalModel;
		if (scope == AiModelScope.EXTERNAL) {
			final String external = properties.externalModel();
			if (external == null || external.isBlank()) {
				scope = AiModelScope.INTERNAL;
			} else {
				model = external.strip();
			}
		}

		String system = SensitiveValueMasker.mask(systemPrompt);
		String user = SensitiveValueMasker.mask(userPrompt);
		if (scope == AiModelScope.EXTERNAL) {
			final SourceCodeExportGuard.Redaction systemRedaction = SourceCodeExportGuard.redact(system);
			final SourceCodeExportGuard.Redaction userRedaction = SourceCodeExportGuard.redact(user);
			if (systemRedaction.blocked() || userRedaction.blocked() || userRedaction.text() == null || userRedaction.text().isBlank()) {
				throw new CustomException(ErrorCode.AI_SOURCE_EXPORT_BLOCKED);
			}
			system = systemRedaction.text();
			user = userRedaction.text();
		}
		return new PreparedPrompt(model, scope, system, user);
	}
}
