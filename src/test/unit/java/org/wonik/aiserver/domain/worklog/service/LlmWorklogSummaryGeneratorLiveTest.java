package org.wonik.aiserver.domain.worklog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest.Entry;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResponseParser;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResultValidator;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.springframework.ai.chat.model.ChatModel;
import org.wonik.aiserver.llm.GovernedChatModel;
import org.wonik.global.common.exception.CustomException;

import tools.jackson.databind.json.JsonMapper;

/**
 * 실제 LLM을 부르는 수동 확인용 테스트. AI_LLM_API_KEY가 없으면 건너뛴다.
 * 필요한 환경변수: AI_LLM_BASE_URL, AI_LLM_MODEL, AI_LLM_API_KEY. 키는 화면에 찍지 않는다.
 * 샘플 업무일지 2개로 요약 초안을 만들고, 걸린 시간과 근거 번호를 확인한다.
 * 평가 데이터셋(JSON)으로 정답률을 재는 테스트는 WorklogSummaryEvalLiveTest에 있다.
 */
@EnabledIfEnvironmentVariable(named = "AI_LLM_API_KEY", matches = ".+")
class LlmWorklogSummaryGeneratorLiveTest {

	private static final Duration BUDGET = Duration.ofSeconds(30);

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final Clock clock = Clock.system(ZoneId.of("Asia/Seoul"));

	@Test
	@DisplayName("[수동] 실제 LLM으로 샘플 업무일지 요약 초안을 만들고 시간과 근거를 확인한다")
	void summarizesSampleWorklogs() {
		LlmWorklogSummaryGenerator generator = new LlmWorklogSummaryGenerator(
			new WorklogSummaryPromptBuilder(jsonMapper),
			realClient(),
			new WorklogSummaryResponseParser(jsonMapper),
			new WorklogSummaryResultValidator(),
			clock,
			true);

		long start = System.nanoTime();
		WorklogSummaryResult result;
		try {
			result = generator.generate(sampleRequest(), BUDGET);
		} catch (CustomException e) {
			System.out.println("[LIVE] 실패 오류코드 = " + e.getErrorCode());
			throw e;
		}
		long millis = (System.nanoTime() - start) / 1_000_000;

		System.out.println("[LIVE] 업무일지 요약 시간(ms) = " + millis);
		print("완료", result.completed());
		print("진행", result.inProgress());
		print("이슈", result.issues());
		System.out.println("[LIVE] 경고 = " + result.warnings());
		System.out.println("[LIVE] 30초 이내 = " + (millis <= BUDGET.toMillis()));

		List<Item> all = new ArrayList<>();
		all.addAll(result.completed());
		all.addAll(result.inProgress());
		all.addAll(result.issues());
		assertThat(all).isNotEmpty();
		Set<Long> inputIds = Set.of(101L, 102L);
		all.forEach(item -> assertThat(inputIds).containsAll(item.sourceWorklogIds()));
	}

	private static void print(final String label, final List<Item> items) {
		items.forEach(item -> System.out.println("[LIVE] " + label + " | " + item.text()
			+ " | 근거 " + item.sourceWorklogIds()));
	}

	private static WorklogSummaryRequest sampleRequest() {
		return new WorklogSummaryRequest(
			LocalDate.of(2026, 11, 26),
			LocalDate.of(2026, 11, 27),
			List.of(
				new Entry(101L, LocalDate.of(2026, 11, 26),
					"완료: 발주 승인 API 초안 작성\n진행: 승인 화면 연동 70%\n이슈: 테스트 데이터 부족"),
				new Entry(102L, LocalDate.of(2026, 11, 27),
					"완료: 승인 화면 연동 마무리\n진행: 통합테스트 8/10 통과\n이슈: 운영 반영은 승인 대기")));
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
