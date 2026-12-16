package org.wonik.aiserver.domain.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
 * 실제 LLM을 부르는 수동 확인용 테스트. AI_LLM_API_KEY가 없으면 건너뛴다.
 * 필요한 환경변수: AI_LLM_BASE_URL, AI_LLM_MODEL, AI_LLM_API_KEY. 키는 화면에 찍지 않는다.
 * 샘플 회의에는 정답 액션아이템 3개와, 액션아이템이 아닌 문장(다음 회의로 미룬 논의) 1개가 들어 있다.
 */
@EnabledIfEnvironmentVariable(named = "AI_LLM_API_KEY", matches = ".+")
class LlmMeetingSummaryGeneratorLiveTest {

	private static final long TARGET_MILLIS = 30_000;

	private static final String MEETING_TEXT = """
		[발주 시스템 주간 회의] 2026-11-26
		참석: 김개발, 이기획, 박QA
		- 외부 연동 방식은 REST로 하기로 결정했다.
		- 승인 화면 디자인은 12월 첫째 주까지 확정하기로 했다.
		- 발주 승인 API 초안은 김개발이 다음 주 금요일까지 만든다.
		- 이기획은 12월 2일까지 승인 정책 문서를 정리해서 공유한다.
		- 박QA가 테스트 계획서를 작성하기로 했는데 일정은 아직 정하지 못했다.
		- 서버 응답이 가끔 느린 문제는 다음 회의에서 다시 이야기하기로 했다.
		""";

	/** 정답 액션아이템(담당자, 기한). 내용 글은 모델마다 달라서 담당자와 기한으로 맞춰 본다. */
	private record Expected(Long assigneeUserId, LocalDate dueDate) {
	}

	private static final List<Expected> EXPECTED = List.of(
		new Expected(11L, LocalDate.of(2026, 12, 4)),
		new Expected(12L, LocalDate.of(2026, 12, 2)),
		new Expected(13L, null));

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final Clock clock = Clock.system(ZoneId.of("Asia/Seoul"));

	@Test
	@DisplayName("[수동] 실제 LLM으로 샘플 회의록을 정리하고 시간과 액션아이템 일치를 확인한다")
	void summarizesSampleMeeting() {
		LlmMeetingSummaryGenerator generator = new LlmMeetingSummaryGenerator(
			new MeetingPromptBuilder(jsonMapper, clock),
			realClient(),
			new MeetingSummaryResponseParser(jsonMapper),
			new MeetingSummaryResultNormalizer(),
			new MeetingSummaryResultValidator());

		long start = System.nanoTime();
		AiMeetingSummaryResult result;
		try {
			result = generator.summarize(sampleRequest());
		} catch (CustomException e) {
			System.out.println("[LIVE] 실패 오류코드 = " + e.getErrorCode());
			throw e;
		}
		long millis = (System.nanoTime() - start) / 1_000_000;

		System.out.println("[LIVE] 회의록 정리 시간(ms) = " + millis);
		System.out.println("[LIVE] 요약 = " + result.summary());
		result.decisions().forEach(decision -> System.out.println("[LIVE] 결정 | " + decision));
		result.actionItems().forEach(item -> System.out.println("[LIVE] 액션 | " + item.content()
			+ " | 담당 " + item.assigneeUserId() + " | 기한 " + item.dueDate()));
		System.out.println("[LIVE] 경고 = " + result.warnings());

		int matched = countMatches(result.actionItems());
		System.out.println("[LIVE] 액션아이템 정답 일치 = " + matched + "/" + EXPECTED.size()
			+ " (추출 " + result.actionItems().size() + "개)");
		System.out.println("[LIVE] 30초 이내 = " + (millis <= TARGET_MILLIS));

		assertThat(result.actionItems()).isNotEmpty();
	}

	/** 정답 하나마다 담당자·기한이 같은 추출 항목을 하나씩 찾아 짝지은 개수. */
	private static int countMatches(final List<AiMeetingActionItem> actual) {
		List<AiMeetingActionItem> remaining = new ArrayList<>(actual);
		int matched = 0;
		for (Expected expected : EXPECTED) {
			for (int i = 0; i < remaining.size(); i++) {
				AiMeetingActionItem item = remaining.get(i);
				if (Objects.equals(item.assigneeUserId(), expected.assigneeUserId())
					&& Objects.equals(item.dueDate(), expected.dueDate())) {
					remaining.remove(i);
					matched++;
					break;
				}
			}
		}
		return matched;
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

	private static AiMeetingSummaryRequest sampleRequest() {
		return new AiMeetingSummaryRequest(
			1L,
			"발주 시스템 주간 회의",
			LocalDate.of(2026, 11, 26),
			MEETING_TEXT,
			List.of(new AiMeetingMember(11L, "김개발"), new AiMeetingMember(12L, "이기획"),
				new AiMeetingMember(13L, "박QA")));
	}
}
