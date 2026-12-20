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

    @Test
    void priorityNumbersMustBelongToTheCurrentEvidenceRow() {
        assertThat(RiskMitigationGenerator.usesOnlyRowQuantities("부족 1.00MD", "가용 5MD, 부족 1MD")).isTrue();
        assertThat(RiskMitigationGenerator.usesOnlyRowQuantities("부족 1MD", "초과 0.60MD, 가용 5MD")).isFalse();
        assertThat(RiskMitigationGenerator.usesOnlyRowQuantities("초과 0.60MD", "초과 0.6MD")).isTrue();
        assertThat(RiskMitigationGenerator.usesOnlyRowQuantities("초과 0.6%", "초과 0.6MD")).isFalse();
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"TASK_1","action":"다른 업무의 1MD를 확보","assumption":"검토"}]
                """));
        assertThat(generator.generate(candidates).source()).isEqualTo("RULE_BASED");
    }

    @Test
    void projectAdviceAcceptsOnlyVerifiedOptionAndReferences() {
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                {"preferredOption":"OPTION_A","rootCause":"TASK_A의 부족 공수와 과부하 확인",
                 "alternativeTradeoffs":"OPTION_A는 종료 지연을 개선할 전망입니다.",
                 "decisionBasis":"인력 여유와 남는 위험을 검토하세요.","priorityReason":"종료 영향을 먼저 검토합니다.",
                 "preconditions":"업무 역량 확인","pmNextSteps":"조건 확인 후 적용 여부를 결정하세요."}
                """));
        assertThat(generator.advise("safe evidence", List.of("OPTION_A"), List.of("OPTION_A","TASK_A"))).isNotNull();
        assertThat(generator.advise("safe evidence", List.of("OPTION_B"), List.of("OPTION_B","TASK_A"))).isNull();
        assertThat(generator.advise("safe evidence", List.of("OPTION_A"), List.of("OPTION_A"))).isNull();
    }

    @Test
    void projectAdviceRejectsUnsupportedNumbersAndDoesNotCallWhenDisabled() {
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                {"preferredOption":"NONE","rootCause":"99점 감소","alternativeTradeoffs":"미확인",
                 "decisionBasis":"검토","priorityReason":"검토","preconditions":"검토","pmNextSteps":"검토"}
                """));
        assertThat(generator.advise("safe evidence", List.of(), List.of())).isNull();
        var disabled = new RiskMitigationGenerator(chatModel, objectMapper, false);
        assertThat(disabled.advise("safe evidence", List.of(), List.of())).isNull();
        verify(chatModel, times(1)).call(any(Prompt.class));
    }
    @Test
    void translatesKnownDisplayCodesWithoutChangingAliasesOrQuantities() {
        assertThat(RiskMitigationGenerator.displayText("TASK_A DELAY_RISK: 1.30MD, SELF_DELAY, PROJECT_END"))
                .isEqualTo("TASK_A 지연 위험: 1.30MD, 자체 지연, 프로젝트 종료일 영향");
        assertThat(RiskMitigationGenerator.displayText("부족 공수가 음수이고 마감이 남음"))
                .isEqualTo("가용 공수에 여유가 있고 마감이 남음");
        assertThat(RiskMitigationGenerator.displayText("OPTION_A NO_DELAY_COUNT"))
                .isEqualTo("OPTION_A NO_DELAY_COUNT");
    }
    @Test
    void reportsRejectedResponseWithoutRecordingContent() throws Exception {
        var metrics = new java.util.ArrayList<RiskMitigationGenerator.CallMetric>();
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("[]"));
        try (var observation = RiskMitigationGenerator.observeCalls(metrics::add)) {
            assertThat(generator.generate(candidates).source()).isEqualTo("RULE_BASED");
        }
        generator.generate(candidates);
        assertThat(metrics).hasSize(1);
        assertThat(metrics.get(0).operation()).isEqualTo("priority");
        assertThat(metrics.get(0).outcome()).isEqualTo("ROW_COUNT");
        assertThat(metrics.get(0).modelMillis()).isGreaterThanOrEqualTo(0L);
    }
    @Test
    void retainsMismatchReasonAndLocatesRejectedField() throws Exception {
        var log = new java.util.ArrayList<RiskMitigationGenerator.CallMetric>();
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"TASK_1","action":"공수 재배정 검토","assumption":"9MD 확보 확인"}]
                """));
        try (var scope = RiskMitigationGenerator.observeCalls(log::add)) {
            assertThat(generator.generate(candidates).source()).isEqualTo("RULE_BASED");
        }
        assertThat(log.get(0).outcome()).isEqualTo("ROW_QUANTITY_MISMATCH");
        assertThat(log.get(0).rejectedRow()).isEqualTo(1);
        assertThat(log.get(0).rejectedField()).isEqualTo("assumption");
    }

    @Test
    void keepsNumbersInEvidenceOnlyEvenWhenQuantityMatches() throws Exception {
        var log = new java.util.ArrayList<RiskMitigationGenerator.CallMetric>();
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"TASK_1","action":"잔여 공수 2MD 확인","assumption":"업무 범위 확인"}]
                """));
        try (var scope = RiskMitigationGenerator.observeCalls(log::add)) {
            assertThat(generator.generate(candidates).source()).isEqualTo("RULE_BASED");
        }
        assertThat(log.get(0).outcome()).isEqualTo("NUMBER_IN_PROSE");
        assertThat(log.get(0).rejectedField()).isEqualTo("action");
    }
}
