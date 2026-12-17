package org.wonik.aiserver.domain.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;

import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.aiserver.llm.ChatModels;

import tools.jackson.databind.json.JsonMapper;

class RiskMitigationGeneratorTest {

    private final ChatModel chatModel =
            mock(ChatModel.class);

    private final JsonMapper objectMapper =
            JsonMapper.builder().build();

    private final RiskMitigationGenerator generator =
            new RiskMitigationGenerator(
                    chatModel,
                    objectMapper,
                    true
            );

    private final List<RiskMitigationGenerator.Candidate> candidates =
            List.of(
                    new RiskMitigationGenerator.Candidate(
                            "TASK_1",
                            "지연 발생, 잔여 공수 2MD, 가용 공수 0MD",
                            "부족 공수 확보 및 일정 재검토",
                            "추가 투입 가능한 인력과 공수 확인"
                    )
            );

    @Test
    void generatesResponseUsingLlm() {

        when(chatModel.call(any(Prompt.class)))
                .thenReturn(
                        ChatModels.reply("""
                            [
                              {
                                "key": "TASK_1",
                                "action": "추가 인력 투입 가능성을 검토하세요.",
                                "assumption": "담당자의 가용 공수 확인이 필요합니다."
                              }
                            ]
                            """)
                );

        final var result =
                generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("LLM");

        assertThat(result.suggestions())
                .hasSize(1);

        assertThat(result.suggestions().get(0).key())
                .isEqualTo("TASK_1");

        assertThat(result.suggestions().get(0).action())
                .isEqualTo("추가 인력 투입 가능성을 검토하세요.");

        final ArgumentCaptor<Prompt> promptCaptor =
                ArgumentCaptor.forClass(Prompt.class);

        verify(chatModel, times(1))
                .call(promptCaptor.capture());

        assertThat(
                AiPrompt.feature(promptCaptor.getValue())
        ).isEqualTo(AiFeature.RISK_RESPONSE);
    }

    @Test
    void returnsFallbackWhenLlmFails() {

        when(chatModel.call(any(Prompt.class)))
                .thenThrow(
                        new IllegalStateException("LLM unavailable")
                );

        final var result =
                generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions().get(0).action())
                .isEqualTo("부족 공수 확보 및 일정 재검토");
    }

    @Test
    void returnsFallbackForInvalidJson() {

        when(chatModel.call(any(Prompt.class)))
                .thenReturn(
                        ChatModels.reply("잘못된 응답 형식")
                );

        final var result =
                generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions())
                .hasSize(1);
    }

    @Test
    void rejectsUnknownTaskKey() {

        when(chatModel.call(any(Prompt.class)))
                .thenReturn(
                        ChatModels.reply("""
                            [
                              {
                                "key": "UNKNOWN_TASK",
                                "action": "담당자 변경 검토",
                                "assumption": "가용 인력 확인"
                              }
                            ]
                            """)
                );

        final var result =
                generator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.suggestions().get(0).key())
                .isEqualTo("TASK_1");
    }

    @Test
    void doesNotCallLlmWhenDisabled() {

        final var disabledGenerator =
                new RiskMitigationGenerator(
                        chatModel,
                        objectMapper,
                        false
                );

        final var result =
                disabledGenerator.generate(candidates);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        verifyNoInteractions(chatModel);
    }

    @Test
    void doesNotCallLlmWhenNoRiskExists() {

        final var result =
                generator.generate(List.of());

        assertThat(result.suggestions())
                .isEmpty();

        verifyNoInteractions(chatModel);
    }
}