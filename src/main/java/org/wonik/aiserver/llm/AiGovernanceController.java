package org.wonik.aiserver.llm;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.global.common.response.ApiResponse;

/**
 * 로그인한 사용자에게 기능별 전송 범위만 알려 준다. 모델 서버 주소와 키는 주지 않는다(NFR-09).
 */
@RestController
@RequestMapping("/api/ai/governance")
public class AiGovernanceController {

	private final AiGovernanceProperties properties;

	public AiGovernanceController(final AiGovernanceProperties properties) {
		this.properties = properties;
	}

	@GetMapping
	public ApiResponse<List<AiFeaturePolicyResponse>> current() {
		return ApiResponse.success(List.of(policy(AiFeature.WBS_DRAFT), policy(AiFeature.MEETING_SUMMARY)));
	}

	private AiFeaturePolicyResponse policy(final AiFeature feature) {
		final AiModelScope configured = properties.scope(feature);
		final boolean externalConfigured = properties.externalModel() != null && !properties.externalModel().isBlank();
		final AiModelScope effective = configured == AiModelScope.EXTERNAL && externalConfigured
			? AiModelScope.EXTERNAL
			: AiModelScope.INTERNAL;
		return new AiFeaturePolicyResponse(feature.name(), effective.name(), false);
	}

	public record AiFeaturePolicyResponse(String feature, String scope, boolean externalSourceAllowed) {
	}
}
