package org.wonik.aiserver.domain.meeting.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class MeetingSummaryResponseParserTest {

	private static final String FULL = """
		{"summary":"발주 승인 일정을 논의했다.",
		 "decisions":["승인 화면은 12월 첫째 주까지 확정한다"],
		 "actionItems":[
		   {"content":"승인 API 초안을 만든다","assigneeUserId":11,"dueDate":"2026-12-04"},
		   {"content":"테스트 계획을 작성한다","assigneeUserId":null,"dueDate":null}],
		 "warnings":["테스트 계획의 담당자가 없다"]}
		""";

	private final MeetingSummaryResponseParser parser = new MeetingSummaryResponseParser(JsonMapper.builder().build());

	@Test
	@DisplayName("정상 답을 결과 표로 옮긴다")
	void parsesFullResponse() {
		AiMeetingSummaryResult result = parser.parse(FULL);

		assertThat(result.summary()).isEqualTo("발주 승인 일정을 논의했다.");
		assertThat(result.decisions()).containsExactly("승인 화면은 12월 첫째 주까지 확정한다");
		assertThat(result.actionItems()).hasSize(2);
		assertThat(result.actionItems().get(0).content()).isEqualTo("승인 API 초안을 만든다");
		assertThat(result.actionItems().get(0).assigneeUserId()).isEqualTo(11L);
		assertThat(result.actionItems().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 4));
		assertThat(result.actionItems().get(1).assigneeUserId()).isNull();
		assertThat(result.actionItems().get(1).dueDate()).isNull();
		assertThat(result.warnings()).containsExactly("테스트 계획의 담당자가 없다");
	}

	@Test
	@DisplayName("JSON 앞뒤의 설명과 코드블록 표시는 버린다")
	void ignoresTextAroundJson() {
		AiMeetingSummaryResult result = parser.parse("정리했습니다.\n```json\n" + FULL + "\n```\n끝");

		assertThat(result.summary()).isEqualTo("발주 승인 일정을 논의했다.");
		assertThat(result.actionItems()).hasSize(2);
	}

	@Test
	@DisplayName("목록이 없거나 null이면 빈 목록으로 읽는다")
	void missingListsBecomeEmpty() {
		AiMeetingSummaryResult result = parser.parse("{\"summary\":\"내용이 거의 없다\",\"decisions\":null}");

		assertThat(result.decisions()).isEmpty();
		assertThat(result.actionItems()).isEmpty();
		assertThat(result.warnings()).isEmpty();
	}

	@Test
	@DisplayName("담당자·기한이 \"null\" 글자나 빈 문자열이면 값이 없는 것으로 읽는다")
	void nullLikeTextIsEmptyValue() {
		AiMeetingSummaryResult result = parser.parse("""
			{"summary":"요약","actionItems":[
			  {"content":"일 1","assigneeUserId":"null","dueDate":"null"},
			  {"content":"일 2","assigneeUserId":"","dueDate":""}]}
			""");

		assertThat(result.actionItems()).allSatisfy(item -> {
			assertThat(item.assigneeUserId()).isNull();
			assertThat(item.dueDate()).isNull();
		});
	}

	@Test
	@DisplayName("담당자 ID가 숫자 모양 문자열이나 11.0이어도 읽는다")
	void assigneeIdAcceptsNumericText() {
		AiMeetingSummaryResult result = parser.parse("""
			{"summary":"요약","actionItems":[
			  {"content":"일 1","assigneeUserId":"11"},
			  {"content":"일 2","assigneeUserId":12.0}]}
			""");

		assertThat(result.actionItems().get(0).assigneeUserId()).isEqualTo(11L);
		assertThat(result.actionItems().get(1).assigneeUserId()).isEqualTo(12L);
	}

	@ParameterizedTest(name = "형식이 틀린 답: {0}")
	@NullAndEmptySource
	@ValueSource(strings = {
		"   ",
		"JSON이 없는 그냥 글",
		"{깨진 JSON",
		"[]",
		"{\"decisions\":[]}",
		"{\"summary\":null}",
		"{\"summary\":123}",
		"{\"summary\":\"요약\",\"decisions\":{}}",
		"{\"summary\":\"요약\",\"decisions\":[1]}",
		"{\"summary\":\"요약\",\"actionItems\":{}}",
		"{\"summary\":\"요약\",\"actionItems\":[\"문자열\"]}",
		"{\"summary\":\"요약\",\"actionItems\":[{\"content\":{\"a\":1}}]}",
		"{\"summary\":\"요약\",\"actionItems\":[{\"content\":\"일\",\"assigneeUserId\":\"김개발\"}]}",
		"{\"summary\":\"요약\",\"actionItems\":[{\"content\":\"일\",\"assigneeUserId\":11.5}]}",
		"{\"summary\":\"요약\",\"actionItems\":[{\"content\":\"일\",\"dueDate\":\"2026/12/04\"}]}",
		"{\"summary\":\"요약\",\"actionItems\":[{\"content\":\"일\",\"dueDate\":\"다음 주\"}]}",
		"{\"summary\":\"요약\",\"warnings\":\"경고\"}"
	})
	@DisplayName("형식이 틀린 답은 502 AI_GENERATION_FAILED로 처리한다")
	void malformedResponses(final String text) {
		assertThatThrownBy(() -> parser.parse(text))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

	@Test
	@DisplayName("오류 메시지와 원인에 LLM 답 원문이 남지 않는다")
	void errorDoesNotLeakResponseText() {
		String secret = "SECRET-ORIGINAL-TEXT-123";
		String text = "{\"summary\":\"" + secret + "\",\"actionItems\":[{\"content\":\"" + secret
			+ "\",\"dueDate\":\"" + secret + "\"}]}";

		assertThatThrownBy(() -> parser.parse(text))
			.isInstanceOfSatisfying(CustomException.class, e -> {
				assertThat(e.getMessage()).doesNotContain(secret);
				assertThat(e.getCause()).isNull();
			});

		assertThatThrownBy(() -> parser.parse("{" + secret + "}"))
			.isInstanceOfSatisfying(CustomException.class, e -> {
				assertThat(e.getMessage()).doesNotContain(secret);
				assertThat(e.getCause()).isNull();
			});
	}
}
