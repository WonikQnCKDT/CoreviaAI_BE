package org.wonik.coreviaai_be.domain.ai.aiagent.service.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AgentRequestTest {

	private static final Instant DEADLINE = Instant.parse("2026-12-14T09:00:30Z");

	@Test
	@DisplayName("질문 앞뒤 공백을 없애고, 빈 요약은 null, 빈 대화·화면 정보는 기본값으로 채운다")
	void normalizes() {
		final AgentRequest request = new AgentRequest(21L, "  보안 규정 찾아줘  ", "  ", null, null, DEADLINE);

		assertThat(request.question()).isEqualTo("보안 규정 찾아줘");
		assertThat(request.contextSummary()).isNull();
		assertThat(request.recentMessages()).isEmpty();
		assertThat(request.pageContext()).isEqualTo(AgentPageContext.EMPTY);
	}

	@Test
	@DisplayName("최근 대화는 복사해서 보관하므로 밖에서 목록을 바꿔도 요청은 바뀌지 않는다")
	void copiesRecentMessages() {
		final List<AgentMessage> messages = new ArrayList<>();
		messages.add(new AgentMessage(AgentMessage.Role.USER, "보안 규정 찾아줘"));
		final AgentRequest request = new AgentRequest(21L, "그건 언제부터야?", null, messages, null, DEADLINE);

		messages.add(new AgentMessage(AgentMessage.Role.ASSISTANT, "찾았습니다"));

		assertThat(request.recentMessages()).hasSize(1);
		assertThatThrownBy(() -> request.recentMessages().add(new AgentMessage(AgentMessage.Role.USER, "x")))
			.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("질문은 500자까지 허용하고 넘으면 거부한다")
	void questionLength() {
		final String max = "가".repeat(AgentRequest.MAX_QUESTION_LENGTH);

		assertThat(new AgentRequest(21L, max, null, null, null, DEADLINE).question()).hasSize(500);
		assertThatThrownBy(() -> new AgentRequest(21L, max + "나", null, null, null, DEADLINE))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("세션 ID·질문·deadline이 없거나 잘못되면 거부한다")
	void rejectsInvalid() {
		assertThatThrownBy(() -> new AgentRequest(null, "질문", null, null, null, DEADLINE))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentRequest(0L, "질문", null, null, null, DEADLINE))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentRequest(21L, "   ", null, null, null, DEADLINE))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentRequest(21L, "질문", null, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("최근 대화에 빈 항목이 있으면 거부한다")
	void rejectsNullMessage() {
		final List<AgentMessage> messages = new ArrayList<>();
		messages.add(null);

		assertThatThrownBy(() -> new AgentRequest(21L, "질문", null, messages, null, DEADLINE))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("대화 한 줄은 말한 쪽과 내용이 있어야 한다")
	void message() {
		assertThatThrownBy(() -> new AgentMessage(null, "내용")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentMessage(AgentMessage.Role.USER, " "))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("화면 정보의 ID는 비어 있거나 0보다 커야 한다")
	void pageContext() {
		assertThat(new AgentPageContext(7L, null).noteId()).isEqualTo(7L);
		assertThatThrownBy(() -> new AgentPageContext(0L, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentPageContext(null, -1L)).isInstanceOf(IllegalArgumentException.class);
	}
}

