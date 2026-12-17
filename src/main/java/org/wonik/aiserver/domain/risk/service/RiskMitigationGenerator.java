package org.wonik.aiserver.domain.risk.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.global.common.masking.SensitiveValueMasker;

import tools.jackson.databind.ObjectMapper;

@Service
public class RiskMitigationGenerator {

    private static final Pattern NUMERIC_PATTERN =
            Pattern.compile("\\p{N}");

    private final ChatModel chatModel;

    private final ObjectMapper objectMapper;

    private final boolean enabled;

    public RiskMitigationGenerator(
            final ChatModel chatModel,

            final ObjectMapper objectMapper,

            @Value("${app.ai.risk-response.enabled:false}")
            final boolean enabled) {

        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
    }

    public record Candidate(
            String key,
            String evidence,
            String fallbackAction,
            String fallbackAssumption) {
    }

    public record Suggestion(
            String key,
            String action,
            String assumption) {
    }

    public record Result(
            String source,
            List<Suggestion> suggestions) {
    }

    /**
     * 기존 유형별 리스크 대응 방안 생성.
     */
    public Result generate(
            final List<Candidate> candidates) {

        return generateInternal(
                candidates,
                false);
    }

    /**
     * 정량 검증이 완료된 대응 방안에 대한
     * 설명 및 적용 전 확인 사항 생성.
     */
    public Result explain(
            final List<Candidate> candidates) {

        return generateInternal(
                candidates,
                true);
    }

    private Result generateInternal(
            final List<Candidate> candidates,
            final boolean explanationOnly) {

        if (candidates.isEmpty()) {

            return new Result(
                    "RULE_BASED",
                    List.of());
        }

        if (!enabled) {

            return fallback(candidates);
        }

        try {

            final String systemPrompt =
                    explanationOnly
                            ? explanationPrompt()
                            : recommendationPrompt();

            final var input =
                    candidates.stream()

                            .map(candidate ->
                                    Map.of(
                                            "key",
                                            candidate.key(),

                                            "evidence",
                                            candidate.evidence()))

                            .toList();

            final String userPrompt =
                    objectMapper.writeValueAsString(input);

            // 기존 Spring AI 모델 및
            // 사내 모델 거버넌스 재사용
            final String answer =
                    AiPrompt.text(
                            chatModel.call(
                                    AiPrompt.of(
                                            AiFeature.RISK_RESPONSE,
                                            systemPrompt,
                                            userPrompt)));

            if (answer == null
                    || answer.isBlank()
                    || answer.length() > 20000) {

                return fallback(candidates);
            }

            final Suggestion[] parsed =
                    objectMapper.readValue(
                            answer,
                            Suggestion[].class);

            if (parsed == null
                    || parsed.length != candidates.size()) {

                return fallback(candidates);
            }

            final List<Suggestion> suggestions =
                    new ArrayList<>();

            for (int i = 0;
                    i < parsed.length;
                    i++) {

                final Suggestion suggestion =
                        parsed[i];

                if (suggestion == null

                        || !candidates.get(i)
                                .key()
                                .equals(
                                        suggestion.key())

                        || !validText(
                                suggestion.action())

                        || !validText(
                                suggestion.assumption())) {

                    return fallback(candidates);
                }

                /*
                 * 정량 검증 대응안의 설명에는
                 * 모델이 새로운 숫자를 작성하지 못하도록 한다.
                 *
                 * 위험 점수, 공수, 날짜는
                 * Backend 계산 필드를 통해 표시한다.
                 */
                if (explanationOnly

                        && (containsNumber(
                                suggestion.action())

                            || containsNumber(
                                    suggestion.assumption()))) {

                    return fallback(candidates);
                }

                suggestions.add(
                        new Suggestion(

                                suggestion.key(),

                                SensitiveValueMasker.mask(
                                        suggestion.action()),

                                SensitiveValueMasker.mask(
                                        suggestion.assumption())));
            }

            return new Result(
                    "LLM",
                    List.copyOf(suggestions));

        } catch (final RuntimeException ex) {

            return fallback(candidates);
        }
    }

    /**
     * 기존 대응 방안 생성 프롬프트.
     */
    private String recommendationPrompt() {

        return """
                당신은 기업 프로젝트 리스크 관리 전문가입니다.

                제공된 리스크 판정 근거를 바탕으로
                실무자가 검토할 수 있는 대응 방안을 작성하세요.

                다음 규칙을 반드시 준수하세요.

                1. 제공된 수치와 판정 결과를 변경하지 않습니다.
                2. 새로운 위험 점수나 예상 감소 효과를 계산하지 않습니다.
                3. 확인되지 않은 지연 원인을 사실처럼 표현하지 않습니다.
                4. 인력 재배치, 일정 조정 등은 검토 대상으로 제안합니다.
                5. 각 대응 방안에 필요한 전제 조건을 포함합니다.
                6. 입력된 업무 순서와 key를 그대로 유지합니다.
                7. 제공되지 않은 업무나 담당자를 추가하지 않습니다.
                8. 한국어로 간결하고 구체적으로 작성합니다.

                아래 JSON 배열 형식으로만 응답하세요.

                [
                  {
                    "key": "입력 key",
                    "action": "구체적인 대응 방안",
                    "assumption": "대응 방안 적용 전 확인할 조건"
                  }
                ]
                """;
    }

    /**
     * 이미 검증된 대응 방안에 대한 설명 프롬프트.
     */
    private String explanationPrompt() {

        return """
                당신은 기업 프로젝트 리스크 관리 전문가입니다.

                제공된 대응 방안은 서버의 리스크 시뮬레이션
                엔진에서 개선 효과가 확인된 결과입니다.

                새 대응 방안을 만들지 말고,
                주어진 대응 방안의 개선 근거와
                적용 전에 확인할 사항만 설명하세요.

                다음 규칙을 반드시 준수하세요.

                1. 기존 대응 방안과 순서를 변경하지 않습니다.
                2. 새로운 업무나 담당자를 추가하지 않습니다.
                3. 위험 점수, 공수, 날짜 등을 임의로 계산하지 않습니다.
                4. 설명과 확인 사항에 숫자를 작성하지 않습니다.
                5. 확인되지 않은 지연 원인을 사실처럼 표현하지 않습니다.
                6. 예상 개선 효과를 확정된 실제 성과처럼 표현하지 않습니다.
                7. action에는 해당 대응 방안의 개선 근거를 작성합니다.
                8. assumption에는 적용 전 확인 사항을 작성합니다.
                9. 입력된 key와 순서를 그대로 유지합니다.
                10. 한국어로 간결하게 작성합니다.

                아래 JSON 배열 형식으로만 응답하세요.

                [
                  {
                    "key": "입력 key",
                    "action": "대응 방안의 예상 개선 근거",
                    "assumption": "실제 적용 전 확인 사항"
                  }
                ]
                """;
    }

    private boolean validText(
            final String text) {

        return text != null
                && !text.isBlank()
                && text.length() <= 500;
    }

    private boolean containsNumber(
            final String text) {

        return NUMERIC_PATTERN
                .matcher(text)
                .find();
    }

    /**
     * LLM 비활성화 또는 호출 실패 시
     * 규칙 기반 설명을 반환한다.
     */
    private Result fallback(
            final List<Candidate> candidates) {

        final List<Suggestion> suggestions =
                candidates.stream()

                        .map(candidate ->
                                new Suggestion(
                                        candidate.key(),

                                        candidate.fallbackAction(),

                                        candidate.fallbackAssumption()))

                        .toList();

        return new Result(
                "RULE_BASED",
                suggestions);
    }
}