package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

import tools.jackson.databind.ObjectMapper;

class RiskMitigationExplanationServiceTest {

    private final RiskMitigationRecommendationService recommendationService =
            mock(RiskMitigationRecommendationService.class);

    private final ChatModel chatModel =
            mock(ChatModel.class);

    @Test
    void returnsRuleBasedExplanationWhenLlmDisabled() {

        var analysis =
                analysis(true);

        when(
                recommendationService.recommend(
                        1L,
                        10L,
                        100L))
                .thenReturn(analysis);

        var result =
                service(false)
                        .explain(
                                1L,
                                10L,
                                100L);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.analysis())
                .isEqualTo(analysis);

        assertThat(result.explanations())
                .hasSize(1);

        assertThat(
                result.explanations()
                        .get(0)
                        .candidateId())
                .isEqualTo(
                        "SUPPORT-1-12");

        assertThat(
                result.explanations()
                        .get(0)
                        .rationale())
                .contains(
                        "위험 점수 감소");

        verifyNoInteractions(chatModel);
    }

    @Test
    void returnsLlmExplanationWithoutChangingRiskScore() {

        var original =
                analysis(true);

        when(
                recommendationService.recommend(
                        1L,
                        10L,
                        100L))
                .thenReturn(original);

        mockAnswer("""
                [
                  {
                    "key": "REC_1",
                    "evidenceCodes": ["RISK_SCORE_DECREASED", "PROJECT_DELAY_DECREASED", "WORKLOAD_COMPARISON_UNKNOWN", "HELPER_SKILL_UNVERIFIED"],
                    "action": "지원 인력 투입으로 부족한 공수를 보완할 수 있습니다.",
                    "assumption": "지원 인력의 가용 공수와 업무 수행 역량을 확인하세요."
                  }
                ]
                """);

        var result =
                service(true)
                        .explain(
                                1L,
                                10L,
                                100L);

        assertThat(result.source())
                .isEqualTo("LLM");

        assertThat(result.analysis())
                .isEqualTo(original);

        var assessment =
                result.analysis()
                        .recommendations()
                        .get(0)
                        .assessment();

        assertThat(
                assessment.beforeScore())
                .isEqualByComparingTo("40");

        assertThat(
                assessment.afterScore())
                .isEqualByComparingTo("18");

        assertThat(
                assessment.riskReduction())
                .isEqualByComparingTo("22");

        assertThat(
                result.explanations()
                        .get(0)
                        .rationale())

                .contains("부족한 공수");
    }

    @Test
    void fallsBackWhenLlmGeneratesNumericClaims() {

        var original =
                analysis(true);

        when(
                recommendationService.recommend(
                        1L,
                        10L,
                        100L))
                .thenReturn(original);

        mockAnswer("""
                [
                  {
                    "key": "REC_1",
                    "action": "위험 점수가 99점 감소합니다.",
                    "assumption": "지원 가능 여부를 확인하세요."
                  }
                ]
                """);

        var result =
                service(true)
                        .explain(
                                1L,
                                10L,
                                100L);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.analysis())
                .isEqualTo(original);

        assertThat(
                result.explanations()
                        .get(0)
                        .rationale())
                .doesNotContain("99점");
    }

    @Test
    void fallsBackWhenLlmCallFails() {

        var original =
                analysis(true);

        when(
                recommendationService.recommend(
                        1L,
                        10L,
                        100L))
                .thenReturn(original);

        when(chatModel.call(any(Prompt.class)))
                .thenThrow(
                        new IllegalStateException(
                                "LLM unavailable"));

        var result =
                service(true)
                        .explain(
                                1L,
                                10L,
                                100L);

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        assertThat(result.analysis())
                .isEqualTo(original);

        assertThat(result.explanations())
                .hasSize(1);
    }

    @Test
    void doesNotCallLlmWhenNoRecommendationsExist() {

        when(
                recommendationService.recommend(
                        1L,
                        10L,
                        100L))

                .thenReturn(
                        analysis(false));

        var result =
                service(true)
                        .explain(
                                1L,
                                10L,
                                100L);

        assertThat(result.explanations())
                .isEmpty();

        assertThat(result.source())
                .isEqualTo("RULE_BASED");

        verifyNoInteractions(chatModel);
    }

    private RiskMitigationExplanationService service(
            final boolean enabled) {

        var generator =
                new RiskMitigationGenerator(
                        chatModel,
                        new ObjectMapper(),
                        enabled);

        return new RiskMitigationExplanationService(
                recommendationService,
                generator);
    }

    private void mockAnswer(
            final String json) {

        ChatResponse response =
                mock(
                        ChatResponse.class,
                        RETURNS_DEEP_STUBS);

        when(
                response.getResult()
                        .getOutput()
                        .getText())
                .thenReturn(json);

        when(chatModel.call(any(Prompt.class)))
                .thenReturn(response);
    }

    private RecommendationView analysis(
            final boolean hasRecommendation) {

        var candidate =
                new Candidate(

                        "SUPPORT-1-12",

                        "지원 인력 투입",

                        List.of(
                                new Change(
                                        ChangeType.SUPPORT,
                                        1L,
                                        Set.of(12L),
                                        new BigDecimal("2"),
                                        day(10),
                                        null,
                                        null,
                                        null,
                                        null)));

        var assessment =
                new Assessment(

                        candidate,

                        EvaluationStatus.IMPROVED,

                        ImpactStatus.PROJECT_END,

                        new BigDecimal("40"),
                        new BigDecimal("18"),
                        new BigDecimal("22"),

                        40,
                        18,
                        22,

                        day(21),
                        day(18),

                        1,
                        0);

        return new RecommendationView(

                100L,
                10L,

                day(9),
                day(10),
                day(16),

                "V1",
                "TEST-RULE",

                40,
                new BigDecimal("40"),

                day(21),
                1,

                true,
                1,
                false,

                hasRecommendation
                        ? List.of(
                                new RankedResponse(
                                        1,
                                        assessment))
                        : List.of());
    }

    private static LocalDate day(
            final int day) {

        return LocalDate.of(
                2026,
                12,
                day);
    }
}