package org.wonik.aiserver.domain.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.GovernedChatModel;

import tools.jackson.databind.json.JsonMapper;

/** Opt-in: synthetic scenarios only. No internal task or user names/IDs or credentials are exported. */
@EnabledIfEnvironmentVariable(named = "RUN_RISK_LLM_SMOKE", matches = "1")
class RiskMitigationExplanationLiveIntegrationTest {
    @Test
    void explainsVerifiedSyntheticCandidatesWithoutInventingNumbers() throws Exception {
        String url = System.getenv("AI_LLM_BASE_URL");
        String model = System.getenv("AI_LLM_MODEL");
        String key = System.getenv("AI_LLM_API_KEY");
        assertThat(url != null && !url.isBlank()).as("LLM URL configured").isTrue();
        assertThat(model != null && !model.isBlank()).as("LLM model configured").isTrue();
        assertThat(key != null && !key.isBlank()).as("LLM key configured").isTrue();

        var mapper = JsonMapper.builder().build();
        var properties = new AiLlmProperties(url, model, key, Duration.ofSeconds(5),
                Duration.ofSeconds(120), Duration.ofSeconds(130), 0,
                Duration.ofMillis(500), Duration.ofSeconds(4));
        var client = GovernedChatModel.connected(properties, AiGovernanceProperties.internalOnly(), Clock.systemUTC());
        var generator = new RiskMitigationGenerator(client, mapper, true);
        var candidates = List.of(
                new RiskMitigationGenerator.Candidate("REC_1",
                        "지원 공수 2 MD, 동일 역할, 기존 담당 부하 116% -> 76%, 지원 담당 부하 40% -> 80%, "
                        + "점수 40 -> 7, 종료 지연 1 -> 0영업일, 남는 지연 발생 1건 및 진행 부진 2건",
                        "검증된 지원 방안의 개선 효과", "역량 및 일정 확인"),
                new RiskMitigationGenerator.Candidate("REC_2",
                        "지원 공수 3 MD, 상이한 역할, 기존 담당 부하 160% -> 100%, 지원 담당 20% -> 80%, "
                        + "점수 60 -> 48, 종료 지연 2영업일로 그대로 유지, 다른 과부하 인력 남음",
                        "검증된 지원 방안의 개선 효과", "역할과 수행 가능 여부 확인"),
                new RiskMitigationGenerator.Candidate("REC_3",
                        "지원 공수 2 MD, 동일 역할, 지원 담당 부하 60% -> 100%, "
                        + "가용 공수 소진, 점수 60 -> 37, 종료 지연 2 -> 1영업일, 최고 부하율 160% 유지",
                        "검증된 지원 방안의 개선 효과", "가용 공수 확인"));
        var result = generator.explain(candidates);
        var folder = Path.of("build/reports/risk-three-projects");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("live-llm-explanation-review.json"),
                mapper.writeValueAsString(result));
        assertThat(result.source()).isEqualTo("LLM");
        assertThat(result.suggestions()).extracting(RiskMitigationGenerator.Suggestion::key)
                .containsExactly("REC_1", "REC_2", "REC_3");
        var numbers = Pattern.compile("\\p{N}");
        for (var suggestion : result.suggestions()) {
            assertThat(suggestion.action()).isNotBlank();
            assertThat(suggestion.assumption()).isNotBlank();
            assertThat(numbers.matcher(suggestion.action()).find()).isFalse();
            assertThat(numbers.matcher(suggestion.assumption()).find()).isFalse();
        }
    }
}
