package org.wonik.aiserver.domain.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResponseParser;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultNormalizer;
import org.wonik.aiserver.domain.meeting.policy.MeetingSummaryResultValidator;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.LlmClient;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class LlmMeetingSummaryGeneratorTest {

	private static final String VALID_ANSWER = """
		{"summary":"API 초안 일정을 논의했다.",
		 "decisions":["승인 화면은 12월 첫째 주까지 확정한다"],
		 "actionItems":[
		   {"content":"승인 API 초안을 만든다","assigneeUserId":11,"dueDate":"2026-12-04"},
		   {"content":"테스트 계획을 작성한다","assigneeUserId":999,"dueDate":null}],
		 "warnings":[]}
		""";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("Asia/Seoul"));

	@Test
	@DisplayName("정상 답이면 정리·검사를 거친 회의록 초안을 돌려준다")
	void summarizesMeeting() {
		LlmMeetingSummaryGenerator generator = generatorWith((system, user) -> VALID_ANSWER);

		AiMeetingSummaryResult result = generator.summarize(request("김개발이 다음 주 금요일까지 API 초안을 만든다."));

		assertThat(result.summary()).isEqualTo("API 초안 일정을 논의했다.");
		assertThat(result.decisions()).hasSize(1);
		assertThat(result.actionItems()).hasSize(2);
		assertThat(result.actionItems().get(0).assigneeUserId()).isEqualTo(11L);
		assertThat(result.actionItems().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 4));
		// 멤버에 없는 담당자(999)는 정리 단계에서 비워지고 경고가 붙는다
		assertThat(result.actionItems().get(1).assigneeUserId()).isNull();
		assertThat(result.warnings()).hasSize(1);
	}

	@Test
	@DisplayName("MEETING_SUMMARY 기능으로 호출하고, 시스템 지시와 회의 내용이 담긴 질문을 보낸다")
	void callsLlmWithMeetingFeatureAndPrompts() {
		List<String> sent = new ArrayList<>();
		List<AiFeature> features = new ArrayList<>();
		LlmClient client = new LlmClient() {
			@Override
			public String chat(final String systemPrompt, final String userPrompt) {
				throw new AssertionError("기능 구분 없는 호출은 쓰지 않는다");
			}

			@Override
			public String chat(final AiFeature feature, final String systemPrompt, final String userPrompt) {
				features.add(feature);
				sent.add(systemPrompt);
				sent.add(userPrompt);
				return VALID_ANSWER;
			}
		};

		generatorWith(client).summarize(request("김개발이 다음 주 금요일까지 API 초안을 만든다."));

		assertThat(features).containsExactly(AiFeature.MEETING_SUMMARY);
		assertThat(sent.get(0)).isNotBlank();
		assertThat(sent.get(1)).contains("주간 회의").contains("김개발이 다음 주 금요일까지 API 초안을 만든다.");
	}

	@Test
	@DisplayName("AI 호출 오류(504 등)는 그대로 전달한다")
	void propagatesLlmError() {
		CustomException timeout = new CustomException(ErrorCode.AI_TIMEOUT);
		LlmMeetingSummaryGenerator generator = generatorWith((system, user) -> {
			throw timeout;
		});

		assertThatThrownBy(() -> generator.summarize(request("회의 메모"))).isSameAs(timeout);
	}

	@Test
	@DisplayName("형식이 틀린 답은 502 AI_GENERATION_FAILED로 처리한다")
	void malformedAnswerFails() {
		LlmMeetingSummaryGenerator generator = generatorWith((system, user) -> "JSON이 없는 그냥 글");

		assertThatThrownBy(() -> generator.summarize(request("회의 메모")))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

	@Test
	@DisplayName("요약이 빈 답은 검사에서 걸러 502 AI_GENERATION_FAILED로 처리한다")
	void invalidContentFails() {
		LlmMeetingSummaryGenerator generator = generatorWith((system, user) -> "{\"summary\":\"   \"}");

		assertThatThrownBy(() -> generator.summarize(request("회의 메모")))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

	@Test
	@DisplayName("회의 텍스트가 비어 있으면 LLM을 부르지 않고 거부한다")
	void blankMeetingTextIsRejectedBeforeCallingLlm() {
		List<String> sent = new ArrayList<>();
		LlmMeetingSummaryGenerator generator = generatorWith((system, user) -> {
			sent.add(user);
			return VALID_ANSWER;
		});

		assertThatThrownBy(() -> generator.summarize(request("   "))).isInstanceOf(IllegalArgumentException.class);
		assertThat(sent).isEmpty();
	}

	private LlmMeetingSummaryGenerator generatorWith(final LlmClient llmClient) {
		return new LlmMeetingSummaryGenerator(
			new MeetingPromptBuilder(jsonMapper, clock),
			llmClient,
			new MeetingSummaryResponseParser(jsonMapper),
			new MeetingSummaryResultNormalizer(),
			new MeetingSummaryResultValidator());
	}

	private static AiMeetingSummaryRequest request(final String meetingText) {
		return new AiMeetingSummaryRequest(
			7L,
			"주간 회의",
			LocalDate.of(2026, 11, 26),
			meetingText,
			List.of(new AiMeetingMember(11L, "김개발")));
	}
}
