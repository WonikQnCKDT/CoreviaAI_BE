package org.wonik.coreviaai_be.domain.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;
import org.wonik.aiserver.domain.answer.api.KbAnswerGenerator;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;
import org.wonik.coreviaai_be.domain.ai.assistant.service.result.AssistantQaResult;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLog;
import org.wonik.global.audit.AuditLogRepository;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class AssistantQaServiceTest {

	private static final AuditActor ACTOR = new AuditActor(12L, null);
	private static final String QUESTION = "배포 일정은 언제야?";
	private static final KnowledgeEvidence RELEASE = new KnowledgeEvidence(12L, 3, "릴리스 규칙", "정기 배포는 목요일이다.", 2);
	private static final KnowledgeEvidence ONCALL = new KnowledgeEvidence(15L, 1, "당직 규칙", "당직은 주 단위로 돈다.", 1);

	private final KnowledgeEvidenceFinder evidenceFinder = mock(KnowledgeEvidenceFinder.class);
	private final KbAnswerGenerator answerGenerator = mock(KbAnswerGenerator.class);
	private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
	private final AssistantQaService service = new AssistantQaService(evidenceFinder, answerGenerator,
		new AuditLogger(auditLogRepository, JsonMapper.builder().build(), Clock.systemUTC()),
		transactionTemplate, Clock.systemUTC(), new AssistantTextMasker("가상상호"));

	/** 가짜 트랜잭션 템플릿이 받은 작업을 바로 실행하게 해서, 감사 로그가 실제로 저장 요청되는지 확인한다. */
	@BeforeEach
	void runTransactionCallbackImmediately() {
		doAnswer(call -> {
			call.<Consumer<TransactionStatus>>getArgument(0).accept(null);
			return null;
		}).when(transactionTemplate).executeWithoutResult(any());
	}

	@Test
	void masksQuestionAndApprovedEvidenceBeforeAnswering() {
		final String question = "가상상호 일정";
		final KnowledgeEvidence evidence = new KnowledgeEvidence(12L, 3, "가상상호 자료", "공정명: 가상공정", 1);
		when(evidenceFinder.find(12L, question)).thenReturn(List.of(evidence));
		when(answerGenerator.answer(any())).thenReturn(new AiKbAnswerResult(true, "일정 확인", List.of(12L)));

		service.ask(ACTOR, question);

		verify(answerGenerator).answer(new AiKbAnswerRequest("**** 일정", List.of(new AiKbDocument(
			12L, "**** 자료", "공정명: ****"))));
		assertThat(savedAuditLog().getDetails()).doesNotContain("가상상호", "가상공정");
	}

	@Test
	void returnsNoEvidenceWithoutCallingAiWhenNoDocumentFound() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of());

		final AssistantQaResult result = service.ask(ACTOR, QUESTION);

		assertThat(result).isEqualTo(AssistantQaResult.noEvidence());
		verifyNoInteractions(answerGenerator);
		assertThat(savedAuditLog().getDetails()).contains("\"outcome\":\"NO_EVIDENCE\"");
	}

	@Test
	void answersWithOnlyTheDocumentsTheAiUsedAndAuditsWithoutQuestionText() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE, ONCALL));
		when(answerGenerator.answer(any()))
			.thenReturn(new AiKbAnswerResult(true, "정기 배포는 목요일입니다.", List.of(12L)));

		final AssistantQaResult result = service.ask(ACTOR, QUESTION);

		assertThat(result.found()).isTrue();
		assertThat(result.answer()).isEqualTo("정기 배포는 목요일입니다.");
		assertThat(result.aiGenerated()).isTrue();
		assertThat(result.sources()).containsExactly(RELEASE);
		verify(answerGenerator).answer(new AiKbAnswerRequest(QUESTION, List.of(
			new AiKbDocument(12L, "릴리스 규칙", "정기 배포는 목요일이다."),
			new AiKbDocument(15L, "당직 규칙", "당직은 주 단위로 돈다."))));

		final AuditLog audit = savedAuditLog();
		assertThat(audit.getAction()).isEqualTo(AuditAction.AI_KB_QA_REQUESTED);
		assertThat(audit.getTargetType()).isEqualTo(AuditTargetType.USER);
		assertThat(audit.getTargetId()).isEqualTo(12L);
		assertThat(audit.getDetails()).contains("\"outcome\":\"ANSWERED\"", "\"usedDocumentCount\":1")
			.doesNotContain("배포 일정");
	}

	@Test
	void keepsTheOrderOfDocumentNumbersTheAiGave() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE, ONCALL));
		when(answerGenerator.answer(any()))
			.thenReturn(new AiKbAnswerResult(true, "답", List.of(15L, 12L)));

		assertThat(service.ask(ACTOR, QUESTION).sources()).containsExactly(ONCALL, RELEASE);
	}

	@Test
	void returnsNoEvidenceWhenAiFindsNoEvidence() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE));
		when(answerGenerator.answer(any())).thenReturn(new AiKbAnswerResult(false, null, List.of()));

		assertThat(service.ask(ACTOR, QUESTION)).isEqualTo(AssistantQaResult.noEvidence());
		assertThat(savedAuditLog().getDetails()).contains("\"outcome\":\"NO_EVIDENCE\"", "\"usedDocumentCount\":0");
	}

	@Test
	void discardsAnswerWhoseDocumentNumbersMatchNoCandidate() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE));
		when(answerGenerator.answer(any())).thenReturn(new AiKbAnswerResult(true, "답", List.of(99L)));

		assertThat(service.ask(ACTOR, QUESTION)).isEqualTo(AssistantQaResult.noEvidence());
	}

	@Test
	void recordsFailureAndRethrowsTheAiError() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE));
		when(answerGenerator.answer(any())).thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));

		assertThatThrownBy(() -> service.ask(ACTOR, QUESTION))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
		assertThat(savedAuditLog().getDetails()).contains("\"outcome\":\"AI_TIMEOUT\"");
	}

	@Test
	void returnsTheOriginalAiErrorEvenIfAuditLoggingFails() {
		when(evidenceFinder.find(12L, QUESTION)).thenReturn(List.of(RELEASE));
		when(answerGenerator.answer(any())).thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));
		when(auditLogRepository.save(any())).thenThrow(new IllegalStateException("db down"));

		assertThatThrownBy(() -> service.ask(ACTOR, QUESTION))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
	}

	private AuditLog savedAuditLog() {
		final ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
		verify(auditLogRepository).save(captor.capture());
		return captor.getValue();
	}
}
