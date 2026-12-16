package org.wonik.aiserver.domain.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.LlmClient;

import tools.jackson.databind.json.JsonMapper;

class RiskResponseGeneratorTest {

    private final LlmClient llmClient =
            mock(LlmClient.class);

    private final JsonMapper objectMapper =
            JsonMapper.builder().build();

    private final RiskResponseGenerator generator =
            new RiskResponseGenerator(
                    llmClient,
                    objectMapper,
                    true
            );

    private final List<RiskResponseGenerator.Candidate> candidates =
            List.of(
                    new RiskResponseGenerator.Candidate(
                            "TASK_1",
                            "지연 발생, 잔여 공수 2MD, 가용 공수 0MD",
                            "부족 공수 확보 및 일정 재검토",
                            "추가 투입 가능한 인력과 공수 확인"
                    )
            );

    @Test
    void generatesResponseUsingLlm() {

        when(llmClient.chat(
                eq(AiFeature.RISK_RESPONSE),
                anyString(),
                anyString()
        )).thenReturn("""
                [
                  {
                    "key": "TASK_1",
                    "action": "추가 인력 투입 가능성을 검토하세요.",
                    "assumption": "담당자의 가용 공수 확인이 필요합니다."
                  }
                ]
                """);

        final var result = generator.generate(candidates);

        assertThat(result.source()).isEqualTo("LLM");

        assertThat(result.suggestions()).hasSize(1);

        assertThat(result.suggestions().get(0).key())
                .isEqualTo("TASK_1");

        assertThat(result.suggestions().get(0).action())
                .isEqualTo("추가 인력 투입 가능성을 검토하세요.");

        verify(llmClient, times(1)).chat(
                eq(AiFeature.RISK_RESPONSE),
                anyString(),
                anyString()
        );
    }

    @Test
    void returnsFallbackWhenLlmFails() {

        when(llmClient.chat(
                eq(AiFeature.RISK_RESPONSE),
                anyString(),
                anyString()
        )).thenThrow(
                new IllegalStateException("LLM unavailable")
        );

        final var result = generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions().get(0).action())
                .isEqualTo("부족 공수 확보 및 일정 재검토");
    }

    @Test
    void returnsFallbackForInvalidJson() {

        when(llmClient.chat(
                eq(AiFeature.RISK_RESPONSE),
                anyString(),
                anyString()
        )).thenReturn("잘못된 응답 형식");

        final var result = generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions()).hasSize(1);
    }

    @Test
    void rejectsUnknownTaskKey() {

        when(llmClient.chat(
                eq(AiFeature.RISK_RESPONSE),
                anyString(),
                anyString()
        )).thenReturn("""
                [
                  {
                    "key": "UNKNOWN_TASK",
                    "action": "담당자 변경 검토",
                    "assumption": "가용 인력 확인"
                  }
                ]
                """);

        final var result = generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions().get(0).key())
                .isEqualTo("TASK_1");
    }

    @Test
    void doesNotCallLlmWhenDisabled() {

        final var disabledGenerator =
                new RiskResponseGenerator(
                        llmClient,
                        objectMapper,
                        false
                );

        final var result =
                disabledGenerator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        verifyNoInteractions(llmClient);
    }

    @Test
    void doesNotCallLlmWhenNoRiskExists() {

        final var result =
                generator.generate(List.of());

        assertThat(result.suggestions()).isEmpty();

        verifyNoInteractions(llmClient);
    }
}