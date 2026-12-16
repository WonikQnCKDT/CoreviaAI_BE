package org.wonik.aiserver.domain.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.WixAiLlmClient;

import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(
        named = "RUN_RISK_LLM_SMOKE",
        matches = "1"
)
class RiskResponseLlmIntegrationTest {

    @Test
    void generatesRealLlmRecommendations() {

        final String baseUrl =
                System.getenv("AI_LLM_BASE_URL");

        final String model =
                System.getenv("AI_LLM_MODEL");

        final String apiKey =
                System.getenv("AI_LLM_API_KEY");

        assertThat(baseUrl)
                .as("LLM 서버 주소 설정 확인")
                .isNotBlank();

        assertThat(model)
                .as("LLM 모델 설정 확인")
                .isNotBlank();

        assertThat(apiKey != null && !apiKey.isBlank())
                .as("LLM API 인증 키 설정 확인")
                .isTrue();

        final JsonMapper objectMapper =
                JsonMapper.builder().build();

        final AiLlmProperties properties =
                new AiLlmProperties(
                        baseUrl,
                        model,
                        apiKey,
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(120),
                        Duration.ofSeconds(130),
                        0,
                        Duration.ofMillis(500),
                        Duration.ofSeconds(4)
                );

        final WixAiLlmClient llmClient =
                new WixAiLlmClient(
                        properties,
                        AiGovernanceProperties.internalOnly(),
                        objectMapper,
                        Clock.systemUTC()
                );

        final RiskResponseGenerator generator =
                new RiskResponseGenerator(
                        llmClient,
                        objectMapper,
                        true
                );

        final var candidates = List.of(

                new RiskResponseGenerator.Candidate(
                        "DELAY_1",
                        "지연 위험, 실제 진척률 40%, "
                        + "남은 공수 6MD, 가용 공수 4MD, "
                        + "부족 공수 2MD",
                        "부족 공수 확보 검토",
                        "추가 가용 인력 확인"
                ),

                new RiskResponseGenerator.Candidate(
                        "OVERLOAD_1",
                        "필요 공수 8MD, 가용 공수 5MD, "
                        + "초과 공수 3MD, 부하율 160%",
                        "업무 재배분 검토",
                        "다른 인력의 가용 공수 확인"
                ),

                new RiskResponseGenerator.Candidate(
                        "IMPACT_1",
                        "프로젝트 종료일 영향, "
                        + "자체 추가 지연 2영업일, "
                        + "영향 후행 업무 3건, "
                        + "영향 마일스톤 2건",
                        "영향 업무 일정 검토",
                        "선후행 업무 관계 확인"
                )
        );

        final var result = generator.generate(candidates);

        // 실제 LLM 호출에 성공했는지 검증
        // 규칙 기반 대체 응답이면 테스트 실패
        assertThat(result.source())
                .isEqualTo("LLM");

        assertThat(result.suggestions())
                .hasSize(3);

        assertThat(result.suggestions())
                .extracting(
                        RiskResponseGenerator.Suggestion::key
                )
                .containsExactly(
                        "DELAY_1",
                        "OVERLOAD_1",
                        "IMPACT_1"
                );

        for (final var suggestion : result.suggestions()) {

            assertThat(suggestion.action())
                    .isNotBlank();

            assertThat(suggestion.assumption())
                    .isNotBlank();

            System.out.println(
                    "리스크 유형: " + suggestion.key()
            );

            System.out.println(
                    "대응 방안: " + suggestion.action()
            );

            System.out.println(
                    "전제 조건: " + suggestion.assumption()
            );
        }
    }
}