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

    @Test
    void phase2MixedResponseKeepsValidRowAndFallsBackOnlyBadRow() {
        var input = List.of(
                new RiskMitigationGenerator.Candidate("TASK_A", "지연 유지", "기본 가", "조건 가", List.of("PROJECT_DELAY_UNCHANGED")),
                new RiskMitigationGenerator.Candidate("TASK_B", "부하 감소", "기본 나", "조건 나", List.of("LOAD_DECREASED")));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"TASK_B","evidenceCodes":["PROJECT_DELAY_DECREASED"],"action":"일정 단축 검토","assumption":"조건 확인"},
                 {"key":"TASK_A","evidenceCodes":["PROJECT_DELAY_UNCHANGED"],"action":"다른 대안 검토","assumption":"일정 확인"}]
                """));
        var result = generator.generate(input);
        assertThat(result.source()).isEqualTo("MIXED");
        assertThat(result.suggestions()).extracting(RiskMitigationGenerator.Suggestion::key)
                .containsExactly("TASK_A", "TASK_B");
        assertThat(result.suggestions()).extracting(RiskMitigationGenerator.Suggestion::action)
                .containsExactly("다른 대안 검토", "기본 나");
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void phase2RejectsDuplicateAndMissingEvidence() {
        var input = List.of(new RiskMitigationGenerator.Candidate("TASK_A", "일정 유지", "기본", "조건",
                List.of("PROJECT_DELAY_UNCHANGED")));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"TASK_A","evidenceCodes":[],"action":"검토","assumption":"조건"}]
                """), ChatModels.reply("""
                [{"key":"TASK_A","evidenceCodes":["PROJECT_DELAY_UNCHANGED"],"action":"검토","assumption":"조건"},
                 {"key":"TASK_A","evidenceCodes":["PROJECT_DELAY_UNCHANGED"],"action":"검토","assumption":"조건"}]
                """));
        assertThat(generator.generate(input).source()).isEqualTo("RULE_BASED");
        assertThat(generator.generate(input).source()).isEqualTo("RULE_BASED");
    }

    @Test
    void phase2AdvisoryRejectsOtherOptionAsDecisionBasis() {
        var fields = java.util.Map.of("rootCause", List.of("PROJECT:CURRENT_RISK"),
                "alternativeTradeoffs", List.of("OPTION_A:RISK_SCORE_DECREASED", "OPTION_B:RISK_SCORE_DECREASED"),
                "decisionBasis", List.of("OPTION_A:RISK_SCORE_DECREASED", "OPTION_B:RISK_SCORE_DECREASED"),
                "priorityReason", List.of("PROJECT:CURRENT_RISK"),
                "preconditions", List.of("PROJECT:CURRENT_RISK"),
                "pmNextSteps", List.of("PROJECT:CURRENT_RISK"));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                {"preferredOption":"OPTION_A","rootCause":"현재 위험 확인","alternativeTradeoffs":"대안 비교",
                "decisionBasis":"선택 근거 검토","priorityReason":"위험 확인","preconditions":"조건 확인","pmNextSteps":"후속 검토",
                "evidenceByField":{"rootCause":["PROJECT:CURRENT_RISK"],"alternativeTradeoffs":["OPTION_B:RISK_SCORE_DECREASED"],
                "decisionBasis":["OPTION_B:RISK_SCORE_DECREASED"],"priorityReason":["PROJECT:CURRENT_RISK"],
                "preconditions":["PROJECT:CURRENT_RISK"],"pmNextSteps":["PROJECT:CURRENT_RISK"]}}
                """));
        assertThat(generator.advise("서버 근거", List.of("OPTION_A","OPTION_B"), List.of("OPTION_A","OPTION_B"), fields)).isNull();
    }

    @Test
    void phase3RejectsUnsupportedTaskShortageDenial() {
        var input = List.of(
                new RiskMitigationGenerator.Candidate("OVERLOAD_1", "담당자 전체 업무 과부하",
                        "전체 배정 일정 확인", "지원 시간 확인", List.of("COMBINED_PERSON_LOAD")),
                new RiskMitigationGenerator.Candidate("OVERLOAD_2", "담당자 전체 업무 과부하",
                        "기본 대응", "기본 조건", List.of("COMBINED_PERSON_LOAD")));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"OVERLOAD_1","evidenceCodes":["COMBINED_PERSON_LOAD"],"action":"개별 업무의 공수 부족이 아니라 담당자의 합산 과부하 위험입니다.","assumption":"배정 일정 확인"},
                 {"key":"OVERLOAD_2","evidenceCodes":["COMBINED_PERSON_LOAD"],"action":"전체 배정 일정을 확인하고 업무 분담을 검토하세요.","assumption":"개별 업무의 공수 부족 여부는 별도로 확인하세요."}]
                """));
        var result = generator.generate(input);
        assertThat(result.source()).isEqualTo("MIXED");
        assertThat(result.suggestions()).extracting(RiskMitigationGenerator.Suggestion::action)
                .containsExactly("전체 배정 일정 확인", "전체 배정 일정을 확인하고 업무 분담을 검토하세요.");
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void phase4RejectsForecastAsObservedButAcceptsForecast() {
        var facts = List.of("IMPACT_STATUS_PROJECT_END", "OWN_ADDITIONAL_DELAY_POSITIVE", "OVERDUE_DAYS_ZERO");
        var input = List.of(
                new RiskMitigationGenerator.Candidate("IMPACT_A", "예상 지연", "기본 대응", "기본 조건", facts),
                new RiskMitigationGenerator.Candidate("IMPACT_B", "예상 지연", "기본 대응", "기본 조건", facts));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"IMPACT_A","evidenceCodes":["IMPACT_STATUS_PROJECT_END","OWN_ADDITIONAL_DELAY_POSITIVE","OVERDUE_DAYS_ZERO"],"action":"해당 업무에서 추가 지연이 발생해 프로젝트 종료일을 넘길 것으로 예상됩니다.","assumption":"완료 조건 확인"},
                 {"key":"IMPACT_B","evidenceCodes":["IMPACT_STATUS_PROJECT_END","OWN_ADDITIONAL_DELAY_POSITIVE","OVERDUE_DAYS_ZERO"],"action":"해당 업무의 완료가 늦어질 것으로 예상됩니다.","assumption":"완료 예정일 확인"}]
                """));
        var result = generator.generate(input);
        assertThat(result.source()).isEqualTo("MIXED");
        assertThat(result.suggestions()).extracting(RiskMitigationGenerator.Suggestion::action)
                .containsExactly("기본 대응", "해당 업무의 완료가 늦어질 것으로 예상됩니다.");
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void phase4RejectsContradictoryProjectDelayDirection() {
        var input = List.of(new RiskMitigationGenerator.Candidate("REC_A", "종료 지연 유지",
                "기본 대응", "기본 조건", List.of("PROJECT_DELAY_UNCHANGED")));
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("""
                [{"key":"REC_A","evidenceCodes":["PROJECT_DELAY_UNCHANGED"],"action":"프로젝트 종료 지연이 줄어듭니다.","assumption":"일정 확인"}]
                """));
        assertThat(generator.explain(input).source()).isEqualTo("RULE_BASED");
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void phase4AdvisoryRequiresCitedDirectLinkAndAssignee() {
        var fields = java.util.Map.of("rootCause", List.of("TASK_A:TASK_CONTEXT", "TASK_B:TASK_CONTEXT",
                    "TASK_C:TASK_CONTEXT", "TASK_A:SHORTAGE_POSITIVE", "TASK_A:PERSON_B:ASSIGNEE", "TASK_A:TO:TASK_B:DEPENDENCY_INBOUND_POSITIVE"),
                "alternativeTradeoffs", List.of("AVAILABILITY:NO_AVAILABLE_HELPER"),
                "decisionBasis", List.of("PROJECT:CURRENT_RISK"),
                "priorityReason", List.of("PROJECT:CURRENT_RISK"),
                "preconditions", List.of("PROJECT:CURRENT_RISK"),
                "pmNextSteps", List.of("PROJECT:CURRENT_RISK"));
        String response = """
                {"preferredOption":"NONE","rootCause":"TASK_A(PERSON_B) → TASK_B","alternativeTradeoffs":"지원 인력 미확인",
                "decisionBasis":"종료 위험 확인","priorityReason":"위험 확인","preconditions":"조건 확인","pmNextSteps":"후속 검토",
                "evidenceByField":{"rootCause":["TASK_A:PERSON_B:ASSIGNEE","TASK_A:TO:TASK_B:DEPENDENCY_INBOUND_POSITIVE","TASK_C:TASK_CONTEXT"],
                "alternativeTradeoffs":["AVAILABILITY:NO_AVAILABLE_HELPER"],"decisionBasis":["PROJECT:CURRENT_RISK"],
                "priorityReason":["PROJECT:CURRENT_RISK"],"preconditions":["PROJECT:CURRENT_RISK"],"pmNextSteps":["PROJECT:CURRENT_RISK"]}}
                """;
        var refs = List.of("TASK_A","TASK_B","TASK_C","PERSON_B");
        when(chatModel.call(any(Prompt.class))).thenReturn(
                ChatModels.reply(response.replace("TASK_A(PERSON_B) → TASK_B", "TASK_A → TASK_C")),
                ChatModels.reply(response.replace("TASK_A(PERSON_B) → TASK_B", "TASK_C(PERSON_B)")),
                ChatModels.reply(response.replace("TASK_A(PERSON_B) → TASK_B", "TASK_A는 공수 부족이 없습니다.")),
                ChatModels.reply(response.replace("TASK_A(PERSON_B) → TASK_B", "TASK_A(PERSON_B) 및 TASK_A → TASK_B")));
        assertThat(generator.advise("서버 근거", List.of(), refs, fields)).isNull();
        assertThat(generator.advise("서버 근거", List.of(), refs, fields)).isNull();
        assertThat(generator.advise("서버 근거", List.of(), refs, fields)).isNull();
        assertThat(generator.advise("서버 근거", List.of(), refs, fields)).isNotNull();
        verify(chatModel, times(4)).call(any(Prompt.class));
    }


    @Test
    void phase5CompactsEvidenceWithoutChangingScope() {
        var fields = new java.util.LinkedHashMap<String, List<String>>();
        fields.put("rootCause", List.of("TASK_A:TASK_CONTEXT", "PROJECT:CURRENT_RISK"));
        fields.put("decisionBasis", List.of("PROJECT:CURRENT_RISK", "OPTION_A:PROJECT_DELAY_UNCHANGED"));
        fields.put("priorityReason", List.of("TASK_A:TASK_CONTEXT", "PROJECT:CURRENT_RISK"));
        fields.put("preconditions", List.of());
        var snapshot = new java.util.LinkedHashMap<>(fields);
        var compact = RiskMitigationGenerator.compactEvidenceByField(fields);
        assertThat(compact)
                .contains("허용 필드=[rootCause, priorityReason] | 근거=[TASK_A:TASK_CONTEXT]")
                .contains("허용 필드=[rootCause, decisionBasis, priorityReason] | 근거=[PROJECT:CURRENT_RISK]")
                .contains("허용 필드=[decisionBasis] | 근거=[OPTION_A:PROJECT_DELAY_UNCHANGED]")
                .containsOnlyOnce("TASK_A:TASK_CONTEXT")
                .containsOnlyOnce("PROJECT:CURRENT_RISK")
                .doesNotContain("preconditions");
        assertThat(fields).isEqualTo(snapshot);
    }

    @Test
    void phase5UsesPoliteReportEndingsWithoutChangingFacts() {
        assertThat(RiskMitigationGenerator.politeReportText(
                "TASK_A는 지연이 예상된다. PERSON_B는 업무 과부하다. 추가 업무 여유가 없다."))
                .isEqualTo("TASK_A는 지연이 예상됩니다. PERSON_B는 업무 과부하 상태입니다. 추가 업무 여유가 없습니다.");
        assertThat(RiskMitigationGenerator.politeReportText(
                "위험 점수 감소가 예상됩니다. 실제 적용 가능 여부를 확인해야 합니다."))
                .isEqualTo("위험 점수 감소가 예상됩니다. 실제 적용 가능 여부를 확인해야 합니다.");
        assertThat(RiskMitigationGenerator.politeReportText("OPTION_A를 먼저 검토한다. 업무량은 1.25MD이다."))
                .isEqualTo("OPTION_A를 먼저 검토합니다. 업무량은 1.25MD입니다.");
    }

}
