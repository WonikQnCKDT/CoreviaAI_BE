package org.wonik.coreviaai_be.domain.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.llm.AiFeature;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.wonik.aiserver.llm.AiPrompt;
import org.wonik.aiserver.llm.ChatModels;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantRouter;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.AssistantResult;
import org.wonik.coreviaai_be.domain.ai.assistant.service.AssistantQaService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.AssistantQaResult;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class AssistantServiceTest {

	private static final AuditActor ACTOR = new AuditActor(12L, null);
	private static final Long NOTE_ID = 77L;
	private static final KnowledgeEvidence RELEASE = new KnowledgeEvidence(12L, 3, "릴리스 규칙", "정기 배포는 목요일이다.", 2);

	private final AssistantRouter router = new AssistantRouter();
	private final NoteService noteService = mock(NoteService.class);
	private final ChatModel chatModel = mock(ChatModel.class);
	private final AssistantQaService kbQaService = mock(AssistantQaService.class);
	private final AuditLogger auditLogger = mock(AuditLogger.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
	private final AssistantService service = new AssistantService(router, noteService, chatModel, kbQaService,
		auditLogger, transactionTemplate);

	@BeforeEach
	void runTransactionCallbackImmediately() {
		doAnswer(call -> {
			call.<Consumer<TransactionStatus>>getArgument(0).accept(null);
			return null;
		}).when(transactionTemplate).executeWithoutResult(any());
	}

	@Test
	void 요약_요청은_열람_가능한_현재_노트만_사내_모델로_요약한다() {
		final Note note = noteWith("출장 경비 정산 절차를 적은 노트", "1. 영수증 제출 2. 결재");
		when(noteService.getNote(12L, NOTE_ID)).thenReturn(new NoteView(note, false));
		when(chatModel.call(any(Prompt.class))).thenAnswer(call -> {
			final Prompt prompt = call.getArgument(0);
			assertThat(AiPrompt.feature(prompt)).isEqualTo(AiFeature.NOTE_SUMMARY);
			assertThat(AiPrompt.user(prompt).getText()).contains("영수증 제출");
			return ChatModels.reply("영수증을 내고 결재를 받는다.");
		});

		final AssistantResult result = service.ask(ACTOR, "현재 노트 요약해줘", NOTE_ID);

		assertThat(result.mode()).isEqualTo(AssistantResult.Mode.SUMMARY);
		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("영수증을 내고 결재를 받는다.");
		assertThat(result.aiGenerated()).isTrue();
		verifyNoInteractions(kbQaService);
	}

	@Test
	void 열람_권한이_없는_노트는_AI에_보내지_않는다() {
		when(noteService.getNote(12L, NOTE_ID)).thenThrow(new CustomException(ErrorCode.NOTE_NOT_FOUND));

		assertThatThrownBy(() -> service.ask(ACTOR, "요약해줘", NOTE_ID))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.NOTE_NOT_FOUND);
		verifyNoInteractions(chatModel, kbQaService);
	}

	@Test
	void 노트가_없으면_요약_요청도_지식_허브로_보낸다() {
		when(kbQaService.ask(ACTOR, "요약해줘")).thenReturn(AssistantQaResult.noEvidence());

		final AssistantResult result = service.ask(ACTOR, "요약해줘", null);

		verify(kbQaService).ask(ACTOR, "요약해줘");
		verifyNoInteractions(noteService, chatModel);
		assertThat(result.mode()).isEqualTo(AssistantResult.Mode.NO_EVIDENCE);
	}

	@Test
	void 요약이_아닌_질문은_현재_노트가_있어도_지식_허브에서_찾는다() {
		when(kbQaService.ask(ACTOR, "배포 일정은 언제야?")).thenReturn(AssistantQaResult.answered("목요일입니다.", List.of(RELEASE)));

		final AssistantResult result = service.ask(ACTOR, "배포 일정은 언제야?", NOTE_ID);

		assertThat(result.mode()).isEqualTo(AssistantResult.Mode.KB_ANSWER);
		assertThat(result.sources()).containsExactly(RELEASE);
		verifyNoInteractions(noteService, chatModel);
	}

	@Test
	void 지식_허브에_근거가_없으면_추측_답변_없이_NO_EVIDENCE다() {
		when(kbQaService.ask(ACTOR, "정보보안 지침")).thenReturn(AssistantQaResult.noEvidence());

		final AssistantResult result = service.ask(ACTOR, "정보보안 지침", null);

		assertThat(result.mode()).isEqualTo(AssistantResult.Mode.NO_EVIDENCE);
		assertThat(result.found()).isFalse();
		assertThat(result.aiGenerated()).isFalse();
	}

	@Test
	void 빈_노트는_AI를_부르지_않는다() {
		when(noteService.getNote(12L, NOTE_ID)).thenReturn(new NoteView(noteWith("제목", "   "), false));

		final AssistantResult result = service.ask(ACTOR, "요약해줘", NOTE_ID);

		assertThat(result.mode()).isEqualTo(AssistantResult.Mode.NO_EVIDENCE);
		verifyNoInteractions(chatModel);
	}

	@Test
	void AI가_빈_답을_주면_생성_실패로_처리한다() {
		when(noteService.getNote(12L, NOTE_ID)).thenReturn(new NoteView(noteWith("제목", "본문"), false));
		when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("  "));

		assertThatThrownBy(() -> service.ask(ACTOR, "요약해줘", NOTE_ID))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.AI_GENERATION_FAILED);
	}

	@Test
	void 긴_노트는_최대_글자_수까지만_AI에_보낸다() {
		final String longBody = "가".repeat(AssistantService.MAX_NOTE_CHARS + 500);
		when(noteService.getNote(12L, NOTE_ID)).thenReturn(new NoteView(noteWith("제목", longBody), false));
		when(chatModel.call(any(Prompt.class))).thenReturn(ChatModels.reply("요약"));

		service.ask(ACTOR, "요약해줘", NOTE_ID);

		final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).call(prompt.capture());
		assertThat(AiPrompt.feature(prompt.getValue())).isEqualTo(AiFeature.NOTE_SUMMARY);
		assertThat(AiPrompt.user(prompt.getValue()).getText()).doesNotContain("가".repeat(AssistantService.MAX_NOTE_CHARS + 1));
	}

	@Test
	void 로그인_사용자가_없으면_거부한다() {
		assertThatThrownBy(() -> service.ask(null, "요약해줘", NOTE_ID))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	private static Note noteWith(final String title, final String content) {
		return Note.of(12L, null, title, content);
	}
}
