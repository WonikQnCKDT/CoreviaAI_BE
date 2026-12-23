package org.wonik.coreviaai_be.domain.ai.assistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentProgressListener;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AgentStage;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.AiAgentService;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentIntent;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentResult;
import org.wonik.global.common.type.SystemRole;
import org.wonik.support.ApiIntegrationTestSupport;

@SpringBootTest(properties = "ASSISTANT_STREAM_LOG_LEVEL=DEBUG")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class AssistantStreamLogIntegrationTest extends ApiIntegrationTestSupport {

	private static final String QUESTION = "question-private-marker";
	private static final String ANSWER = "answer-private-marker";

	@MockitoBean
	private AiAgentService agentService;

	@Test
	void logsFirstModelTextAndCompletionWithoutConversationContent(final CapturedOutput output) throws Exception {
		when(agentService.answer(any(), any(), any())).thenAnswer(call -> {
			final AgentProgressListener progress = call.getArgument(2);
			progress.onStage(AgentStage.GENERATING);
			progress.onAnswerDelta("delta-private-marker");
			progress.onAnswerDelta(ANSWER);
			return AgentResult.answered(AgentIntent.COMPOSITE, ANSWER, true, List.of());
		});

		final String sse = ask();
		assertThat(sse).contains("event:start", "event:delta", ANSWER, "event:done");
		final String start = sse.lines().filter(line -> line.startsWith("data:")).findFirst().orElseThrow();
		final String requestId = jsonMapper.readTree(start.substring(5)).get("requestId").asString();
		final List<String> logs = output.getAll().lines().filter(line -> line.contains("assistant.stream ")).toList();
		assertThat(logs).hasSize(3).allSatisfy(line -> assertThat(line).contains("DEBUG", "requestId=" + requestId));
		assertThat(logs.get(0)).endsWith("event=started");
		assertThat(logs.get(1)).contains("event=first_model_text elapsedMs=");
		assertThat(logs.get(2)).contains("event=done outcome=ANSWERED aiGenerated=true elapsedMs=");
		assertThat(output.getAll()).doesNotContain(QUESTION, ANSWER, "delta-private-marker");
	}

	@Test
	void logsOnlyTheErrorCodeOnFailure(final CapturedOutput output) throws Exception {
		when(agentService.answer(any(), any(), any())).thenThrow(new IllegalStateException("provider-private-marker"));

		assertThat(ask()).contains("event:error", "INTERNAL_SERVER_ERROR").doesNotContain("event:done");
		assertThat(output.getAll()).contains("event=error code=INTERNAL_SERVER_ERROR")
			.doesNotContain("event=done", "event=first_model_text", QUESTION, "provider-private-marker");
	}

	private String ask() throws Exception {
		saveUser("stream01", USER_PASSWORD, SystemRole.USER, saveDepartment("개발팀", null).getId());
		final MvcResult result = postJson("/api/ai/assistant/stream", loginOk("stream01", USER_PASSWORD),
			body("question", QUESTION)).andExpect(status().isOk()).andExpect(request().asyncStarted()).andReturn();
		result.getAsyncResult();
		return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
	}
}
