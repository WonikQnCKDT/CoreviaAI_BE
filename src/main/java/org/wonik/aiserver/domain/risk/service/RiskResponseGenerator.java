package org.wonik.aiserver.domain.risk.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.global.common.masking.SensitiveValueMasker;

import tools.jackson.databind.ObjectMapper;

@Service
public class RiskResponseGenerator {

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final boolean enabled;

    public RiskResponseGenerator(
            final ChatModel chatModel,
            final ObjectMapper objectMapper,
            @Value("${app.ai.risk-response.enabled:false}")
            final boolean enabled
    ) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
    }

    public record Candidate(
            String key,
            String evidence,
            String fallbackAction,
            String fallbackAssumption
    ) {}

    public record Suggestion(
            String key,
            String action,
            String assumption
    ) {}

    public record Result(
            String source,
            List<Suggestion> suggestions
    ) {}

    public Result generate(final List<Candidate> candidates) {

        if (candidates.isEmpty()) {
            return new Result("RULE_BASED", List.of());
        }

        if (!enabled) {
            return fallback(candidates);
        }

        try {

            final String systemPrompt = """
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

            final var input = candidates.stream()
                    .map(candidate -> Map.of(
                            "key", candidate.key(),
                            "evidence", candidate.evidence()
                    ))
                    .toList();

            final String userPrompt =
                    objectMapper.writeValueAsString(input);

            // 기존 Spring AI 모델 정책 및 호출 구조 재사용
            final String answer = AiPrompt.text(
                    chatModel.call(
                            AiPrompt.of(
                                    AiFeature.RISK_RESPONSE,
                                    systemPrompt,
                                    userPrompt
                            )
                    )
            );

            if (answer == null
                    || answer.isBlank()
                    || answer.length() > 20000) {

                return fallback(candidates);
            }

            final Suggestion[] parsed =
                    objectMapper.readValue(
                            answer,
                            Suggestion[].class
                    );

            if (parsed == null
                    || parsed.length != candidates.size()) {

                return fallback(candidates);
            }

            final List<Suggestion> suggestions =
                    new ArrayList<>();

            for (int i = 0; i < parsed.length; i++) {

                final Suggestion suggestion = parsed[i];

                if (suggestion == null
                        || !candidates.get(i).key()
                                .equals(suggestion.key())
                        || !validText(suggestion.action())
                        || !validText(suggestion.assumption())) {

                    return fallback(candidates);
                }

                suggestions.add(
                        new Suggestion(
                                suggestion.key(),
                                SensitiveValueMasker.mask(
                                        suggestion.action()
                                ),
                                SensitiveValueMasker.mask(
                                        suggestion.assumption()
                                )
                        )
                );
            }

            return new Result(
                    "LLM",
                    List.copyOf(suggestions)
            );

        } catch (final RuntimeException ex) {

            return fallback(candidates);
        }
    }

    private boolean validText(final String text) {

        return text != null
                && !text.isBlank()
                && text.length() <= 500;
    }

    private Result fallback(
            final List<Candidate> candidates
    ) {

        final List<Suggestion> suggestions =
                candidates.stream()
                        .map(candidate -> new Suggestion(
                                candidate.key(),
                                candidate.fallbackAction(),
                                candidate.fallbackAssumption()
                        ))
                        .toList();

        return new Result(
                "RULE_BASED",
                suggestions
        );
    }
}