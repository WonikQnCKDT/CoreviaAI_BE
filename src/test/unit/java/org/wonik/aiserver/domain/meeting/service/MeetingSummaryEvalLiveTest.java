package org.wonik.aiserver.domain.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResponseParser;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultNormalizer;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultValidator;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.springframework.ai.chat.model.ChatModel;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.global.common.exception.CustomException;

import tools.jackson.databind.json.JsonMapper;

/**
 * AI-02 평가 데이터셋(회의록 MTG-S01~S15)으로 실제 LLM 성능을 재는 수동 테스트.
 * AI_LLM_API_KEY가 없으면 건너뛴다. 필요한 환경변수: AI_LLM_BASE_URL, AI_LLM_MODEL, AI_LLM_API_KEY.
 * 케이스는 src/test/unit/resources/ai-eval/meeting-eval-cases.json에 있다.
 * 목표: Action F1 0.80 이상, 필드 정확도 0.80 이상, 케이스별 30초 이내.
 */
@EnabledIfEnvironmentVariable(named = "AI_LLM_API_KEY", matches = ".+")
class MeetingSummaryEvalLiveTest {

	private static final long TARGET_MILLIS = 30_000;
	private static final double TARGET_SCORE = 0.8;
	private static final String CASES_FILE = "/ai-eval/meeting-eval-cases.json";

	record EvalFile(List<EvalCase> cases) {
	}

	record EvalCase(String id, String title, String heldDate, List<AiMeetingMember> members, String meetingText,
		Boolean skip, String skipReason, Expect expect) {
	}

	record Expect(Integer decisionsMax, List<String> decisionContains, List<String> summaryContains,
		Boolean checkActions, List<ExpectedAction> actions) {
	}

	record ExpectedAction(List<String> keywords, Long assigneeUserId, String dueDate, Boolean checkDueDate,
		Boolean checkAssignee) {
	}

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final Clock clock = Clock.system(ZoneId.of("Asia/Seoul"));

	@Test
	@DisplayName("[수동] AI-02 평가 데이터셋으로 회의록 정리 성능을 잰다")
	void evaluatesMeetingSummary() {
		LlmMeetingSummaryGenerator generator = new LlmMeetingSummaryGenerator(
			new MeetingPromptBuilder(jsonMapper, clock),
			realClient(),
			new MeetingSummaryResponseParser(jsonMapper),
			new MeetingSummaryResultNormalizer(),
			new MeetingSummaryResultValidator());

		int totalExpected = 0;
		int totalExtracted = 0;
		int totalMatched = 0;
		int totalFieldOk = 0;
		int casesRun = 0;
		int casesPassed = 0;
		long maxMillis = 0;

		for (EvalCase evalCase : loadCases()) {
			if (Boolean.TRUE.equals(evalCase.skip())) {
				System.out.println("[EVAL] " + evalCase.id() + " 건너뜀 - " + evalCase.skipReason());
				continue;
			}
			casesRun++;
			List<String> problems = new ArrayList<>();
			long start = System.nanoTime();
			AiMeetingSummaryResult result = null;
			try {
				result = generator.summarize(toRequest(evalCase));
			} catch (CustomException e) {
				problems.add("호출 실패 " + e.getErrorCode());
			}
			long millis = (System.nanoTime() - start) / 1_000_000;
			maxMillis = Math.max(maxMillis, millis);
			if (millis > TARGET_MILLIS) {
				problems.add("30초 초과 " + millis + "ms");
			}

			if (result != null) {
				Expect expect = evalCase.expect();
				checkDecisions(expect, result, problems);

				if (!Boolean.FALSE.equals(expect.checkActions())) {
					List<AiMeetingActionItem> remaining = new ArrayList<>(result.actionItems());
					List<ExpectedAction> expectedActions = expect.actions() == null ? List.of() : expect.actions();
					totalExpected += expectedActions.size();
					totalExtracted += result.actionItems().size();
					for (ExpectedAction expected : expectedActions) {
						AiMeetingActionItem found = take(remaining, expected);
						if (found == null) {
							problems.add("액션 못 찾음 " + expected.keywords());
							continue;
						}
						totalMatched++;
						if (fieldsMatch(found, expected, problems)) {
							totalFieldOk++;
						}
					}
					if (!remaining.isEmpty()) {
						remaining.forEach(item -> problems.add("정답에 없는 액션 '" + item.content() + "'"));
					}
				}
				System.out.println("[EVAL] " + evalCase.id() + " | " + millis + "ms | 결정 " + result.decisions().size()
					+ " | 액션 " + result.actionItems().size());
				result.actionItems().forEach(item -> System.out.println("[EVAL]    액션 | " + item.content()
					+ " | 담당 " + item.assigneeUserId() + " | 기한 " + item.dueDate()));
				result.decisions().forEach(decision -> System.out.println("[EVAL]    결정 | " + decision));
			}

			boolean passed = problems.isEmpty();
			if (passed) {
				casesPassed++;
			}
			System.out.println("[EVAL] " + evalCase.id() + " " + evalCase.title() + " => " + (passed ? "PASS" : "FAIL")
				+ (passed ? "" : " " + problems));
		}

		double f1 = totalExpected + totalExtracted == 0 ? 1.0 : 2.0 * totalMatched / (totalExpected + totalExtracted);
		double fieldAccuracy = totalExpected == 0 ? 1.0 : (double) totalFieldOk / totalExpected;
		System.out.println("[EVAL] ===== 결과 =====");
		System.out.println("[EVAL] 케이스 통과 = " + casesPassed + "/" + casesRun);
		System.out.println("[EVAL] 액션 정답 " + totalExpected + "개, 추출 " + totalExtracted + "개, 내용 일치 " + totalMatched
			+ "개, 담당·기한까지 일치 " + totalFieldOk + "개");
		System.out.println("[EVAL] Action F1 = " + String.format("%.2f", f1) + " (목표 " + TARGET_SCORE + ")");
		System.out.println("[EVAL] 필드 정확도 = " + String.format("%.2f", fieldAccuracy) + " (목표 " + TARGET_SCORE + ")");
		System.out.println("[EVAL] 가장 느린 케이스(ms) = " + maxMillis + " (목표 " + TARGET_MILLIS + ")");

		assertThat(f1).isGreaterThanOrEqualTo(TARGET_SCORE);
		assertThat(fieldAccuracy).isGreaterThanOrEqualTo(TARGET_SCORE);
		assertThat(maxMillis).isLessThanOrEqualTo(TARGET_MILLIS);
	}

	private static void checkDecisions(final Expect expect, final AiMeetingSummaryResult result,
		final List<String> problems) {
		if (expect.decisionsMax() != null && result.decisions().size() > expect.decisionsMax()) {
			problems.add("결정사항이 너무 많음 " + result.decisions());
		}
		if (expect.decisionContains() != null) {
			for (String keyword : expect.decisionContains()) {
				boolean found = result.decisions().stream().anyMatch(decision -> decision.contains(keyword));
				if (!found) {
					problems.add("결정사항에 '" + keyword + "' 없음");
				}
			}
		}
		if (expect.summaryContains() != null) {
			String summary = result.summary() == null ? "" : result.summary();
			for (String keyword : expect.summaryContains()) {
				if (!summary.contains(keyword)) {
					problems.add("요약에 '" + keyword + "' 없음");
				}
			}
		}
	}

	/** 키워드가 내용에 들어 있는 추출 항목을 하나 찾아 목록에서 빼고 돌려준다. */
	private static AiMeetingActionItem take(final List<AiMeetingActionItem> remaining, final ExpectedAction expected) {
		for (int i = 0; i < remaining.size(); i++) {
			AiMeetingActionItem item = remaining.get(i);
			boolean hit = item.content() != null
				&& expected.keywords().stream().anyMatch(keyword -> item.content().contains(keyword));
			if (hit) {
				return remaining.remove(i);
			}
		}
		return null;
	}

	private static boolean fieldsMatch(final AiMeetingActionItem found, final ExpectedAction expected,
		final List<String> problems) {
		boolean ok = true;
		if (!Boolean.FALSE.equals(expected.checkAssignee())
			&& !Objects.equals(found.assigneeUserId(), expected.assigneeUserId())) {
			problems.add("담당자 틀림 " + expected.keywords() + " 기대 " + expected.assigneeUserId() + " 실제 "
				+ found.assigneeUserId());
			ok = false;
		}
		LocalDate expectedDue = expected.dueDate() == null ? null : LocalDate.parse(expected.dueDate());
		if (!Boolean.FALSE.equals(expected.checkDueDate()) && !Objects.equals(found.dueDate(), expectedDue)) {
			problems.add("기한 틀림 " + expected.keywords() + " 기대 " + expectedDue + " 실제 " + found.dueDate());
			ok = false;
		}
		return ok;
	}

	private List<EvalCase> loadCases() {
		try (InputStream in = getClass().getResourceAsStream(CASES_FILE)) {
			assertThat(in).as("평가 케이스 파일 " + CASES_FILE).isNotNull();
			return jsonMapper.readValue(in, EvalFile.class).cases();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static AiMeetingSummaryRequest toRequest(final EvalCase evalCase) {
		LocalDate heldDate = evalCase.heldDate() == null ? null : LocalDate.parse(evalCase.heldDate());
		return new AiMeetingSummaryRequest(1L, evalCase.title(), heldDate, evalCase.meetingText(), evalCase.members());
	}

	private ChatModel realClient() {
		String baseUrl = System.getenv("AI_LLM_BASE_URL");
		String model = System.getenv("AI_LLM_MODEL");
		String apiKey = System.getenv("AI_LLM_API_KEY");
		assumeTrue(baseUrl != null && !baseUrl.isBlank(), "AI_LLM_BASE_URL이 없다");
		assumeTrue(model != null && !model.isBlank(), "AI_LLM_MODEL이 없다");

		AiLlmProperties properties = new AiLlmProperties(baseUrl, model, apiKey, Duration.ofSeconds(5),
			Duration.ofSeconds(120), Duration.ofSeconds(180), 2, Duration.ofMillis(500), Duration.ofSeconds(4));
		return GovernedChatModel.connected(properties, AiGovernanceProperties.internalOnly(), clock);
	}
}