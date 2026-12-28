package org.wonik.aiserver.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.AuditingToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.GuardedToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.document.ReadDocumentTool;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskDetail;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.Sleeper;

import reactor.core.publisher.Flux;

/** 실제 Spring AI 도구 반복에서 두 번째 모델 요청을 검사한다. DB와 모델은 대역만 사용한다. */
class DocumentModelMaskingIntegrationTest {

	private static final String TITLE = "주간 보고 가상상호";
	private static final String BODY = "시범 일정 확정\n담당 테스트가명P1 고객 가상업체P1 공정 모의공정P1";

	private final NoteService notes = mock(NoteService.class);
	private final KnowledgeHubBrowseService knowledge = mock(KnowledgeHubBrowseService.class);
	private final MeetingService meetings = mock(MeetingService.class);
	private final TaskDetailService tasks = mock(TaskDetailService.class);
	private final ProjectDataGuard guard = mock(ProjectDataGuard.class);
	private final ChatModel delegate = mock(ChatModel.class);
	private GovernedChatModel model;

	@ParameterizedTest(name = "{0} 열람 허용 여부 {1}")
	@CsvSource({"NOTE,true", "KB,true", "MEETING,true", "TASK,true",
		"NOTE,false", "KB,false", "MEETING,false", "TASK,false"})
	@DisplayName("모델은 허용된 문서의 마스킹 결과 또는 조회 불가 오류만 받는다")
	void sendsOnlyAllowedText(final String kind, final boolean allowed) {
		when(guard.canReadProjects(4L)).thenReturn(true);
		if (allowed) {
			allowDocuments();
		} else {
			denyDocuments();
		}

		final Prompt prompt = invokeDocumentTool(kind);

		final List<String> responses = prompt.getInstructions().stream()
			.filter(ToolResponseMessage.class::isInstance)
			.map(ToolResponseMessage.class::cast)
			.flatMap(message -> message.getResponses().stream())
			.map(response -> response.responseData())
			.toList();
		assertThat(responses).hasSize(1);
		final String result = responses.get(0);
		assertThat(result).doesNotContain("테스트가명P1", "가상업체P1", "모의공정P1", "가상상호", "가상작성자", "가상담당자");
		if (allowed) {
			assertThat(result).contains("주간 보고 ****", "시범 일정 확정", "담당 **** 고객 **** 공정 ****");
		} else {
			assertThat(result).isEqualTo("{\"error\":\"NOT_FOUND\"}");
		}
	}

	private Prompt invokeDocumentTool(final String kind) {
		final ReadDocumentTool tool = new ReadDocumentTool(notes, knowledge, mock(KnowledgeHubCompanyNoteService.class),
			meetings, tasks, guard, new AssistantTextMasker("가상상호"));
		final GuardedToolCallback callback = new GuardedToolCallback(ToolCallbacks.from(tool)[0],
			new ToolResultLimiter(ToolResultLimiter.DEFAULT_MAX_CHARS),
			new AuditingToolCallback(mock(AuditLogger.class), mock(TransactionTemplate.class)));
		final AssistantMessage.ToolCall request = new AssistantMessage.ToolCall("local", "function",
			AgentToolNames.READ_DOCUMENT, "{\"sourceType\":\"" + kind + "\",\"sourceId\":11,\"projectId\":7}");
		final AssistantMessage reply = AssistantMessage.builder().content("").toolCalls(List.of(request)).build();
		final ChatGenerationMetadata metadata = ChatGenerationMetadata.builder().finishReason("tool_calls").build();
		when(delegate.getOptions()).thenReturn(OpenAiChatOptions.builder().model("local").build());
		when(delegate.stream(any(Prompt.class)))
			.thenReturn(Flux.just(new ChatResponse(List.of(new Generation(reply, metadata)))))
			.thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("완료"))))));

		final Duration timeout = Duration.ofSeconds(10);
		final AiLlmProperties properties = new AiLlmProperties("http://127.0.0.1", "local", null,
			timeout, timeout, timeout, 0, timeout, timeout);
		model = new GovernedChatModel(delegate, properties, Clock.systemUTC(), Sleeper.SYSTEM, () -> 0L,
			new PromptGovernance(AiGovernanceProperties.internalOnly()), AiFastModelProperties.none(),
			() -> ChatClient.builder(model));
		model.streamWithTools("문서 요약", List.of(), "요약해 줘", AiFeature.CHAT_ASSISTANT, List.of(callback),
			Map.of(ToolContextKeys.ACTOR, new AuditActor(4L, null), ToolContextKeys.USER_ID, 4L,
				ToolContextKeys.COLLECTOR, new ToolCallCollector(), ToolContextKeys.SEEN_CALLS, new HashSet<String>()),
			timeout, delta -> {});

		final ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
		verify(delegate, times(2)).stream(prompts.capture());
		return prompts.getValue();
	}

	private void allowDocuments() {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(11L);
		when(note.getTitle()).thenReturn(TITLE);
		when(note.getContent()).thenReturn(BODY);
		when(notes.getNote(4L, 11L)).thenReturn(new NoteView(note, false));
		when(knowledge.getPublished(4L, 11L)).thenReturn(new KnowledgeHubEntryView(11L, 5L, 9L, 3, TITLE, BODY));
		when(meetings.get(4L, 7L, 11L)).thenReturn(new MeetingDetailResult(11L, 7L, TITLE, Instant.EPOCH, BODY,
			2L, "가상작성자", 1L, List.of(), List.of(), List.of(), Instant.EPOCH, Instant.EPOCH));
		final WbsTask task = mock(WbsTask.class);
		when(task.getId()).thenReturn(11L);
		when(task.getName()).thenReturn(TITLE);
		when(task.getDescription()).thenReturn(BODY);
		when(tasks.find(4L, 7L, 11L)).thenReturn(new TaskDetail(task, Map.of(3L, "가상담당자"), "가상작성자", false));
	}

	private void denyDocuments() {
		when(notes.getNote(4L, 11L)).thenThrow(new CustomException(ErrorCode.NOTE_NOT_FOUND));
		when(knowledge.getPublished(4L, 11L)).thenThrow(new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));
		when(meetings.get(4L, 7L, 11L)).thenThrow(new CustomException(ErrorCode.MEETING_NOT_FOUND));
		when(tasks.find(4L, 7L, 11L)).thenThrow(new CustomException(ErrorCode.WBS_TASK_NOT_FOUND));
	}
}
