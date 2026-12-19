package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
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
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 지식 허브 질문 응답(FR-KB-03). 질문한 사용자가 볼 수 있는 승인된 지식 허브 문서에서만 근거를 찾아 AI가 답하게 한다.
 * <p>
 * 흐름: 근거 문서 찾기 → (없으면 AI를 부르지 않고 "관련 문서 없음") → AI 호출(트랜잭션 밖) → 근거 문서 연결 → 감사 로그(NFR-07).
 * 근거가 없는 답은 돌려주지 않는다. 질문 원문은 감사 로그와 어디에도 남기지 않고 길이만 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantQaService {

	private static final String OUTCOME_ANSWERED = "ANSWERED";
	private static final String OUTCOME_NO_EVIDENCE = "NO_EVIDENCE";

	private final KnowledgeEvidenceFinder evidenceFinder;
	private final KbAnswerGenerator answerGenerator;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;
	private final AssistantTextMasker masker;

	public AssistantQaResult ask(final AuditActor actor, final String question) {
		final List<KnowledgeEvidence> evidences = evidenceFinder.find(actor.userId(), question);
		if (evidences.isEmpty()) {
			recordRequest(actor, question, OUTCOME_NO_EVIDENCE, 0, 0, Duration.ZERO);
			return AssistantQaResult.noEvidence();
		}

		final Instant startedAt = clock.instant();
		final AiKbAnswerResult answer;
		try {
			answer = answerGenerator.answer(toRequest(question, evidences));
		} catch (final CustomException failure) {
			recordFailedRequest(actor, question, evidences.size(), failure.getErrorCode().name(),
				Duration.between(startedAt, clock.instant()));
			throw failure;
		}
		final Duration latency = Duration.between(startedAt, clock.instant());

		final List<KnowledgeEvidence> sources = answer.found() ? sourcesOf(evidences, answer.usedDocumentIds()) : List.of();
		if (sources.isEmpty()) {
			if (answer.found()) {
				log.warn("AI 답의 근거 문서 번호가 후보 문서와 맞지 않아 답을 버렸습니다.");
			}
			recordRequest(actor, question, OUTCOME_NO_EVIDENCE, evidences.size(), 0, latency);
			return AssistantQaResult.noEvidence();
		}
		recordRequest(actor, question, OUTCOME_ANSWERED, evidences.size(), sources.size(), latency);
		return AssistantQaResult.answered(answer.answer(), sources);
	}

	private AiKbAnswerRequest toRequest(final String question, final List<KnowledgeEvidence> evidences) {
		return new AiKbAnswerRequest(masker.mask(question), evidences.stream()
			.map(evidence -> new AiKbDocument(evidence.registrationId(),
				masker.mask(evidence.title()), masker.mask(evidence.content())))
			.toList());
	}

	/** AI가 쓴 근거 번호 순서대로 근거 문서를 돌려준다. 후보에 없는 번호는 건너뛴다. */
	private static List<KnowledgeEvidence> sourcesOf(final List<KnowledgeEvidence> evidences, final List<Long> usedIds) {
		final Map<Long, KnowledgeEvidence> byId = evidences.stream()
			.collect(Collectors.toMap(KnowledgeEvidence::registrationId, Function.identity(), (first, second) -> first));
		return usedIds.stream().map(byId::get).filter(Objects::nonNull).toList();
	}

	/** AI 호출이 실패해도 감사 로그를 남기려고 시도한다. 기록이 실패해도 사용자에게는 원래 AI 오류를 돌려준다. */
	private void recordFailedRequest(final AuditActor actor, final String question, final int evidenceCount,
		final String outcome, final Duration latency) {
		try {
			recordRequest(actor, question, outcome, evidenceCount, 0, latency);
		} catch (final RuntimeException auditFailure) {
			log.error("질문 응답 실패를 감사 로그에 남기지 못했습니다: userId={}", actor.userId(), auditFailure);
		}
	}

	private void recordRequest(final AuditActor actor, final String question, final String outcome,
		final int evidenceCount, final int usedDocumentCount, final Duration latency) {
		final AuditChanges changes = AuditChanges.create()
			.value("questionLength", question == null ? 0 : question.length())
			.value("evidenceCount", evidenceCount)
			.value("usedDocumentCount", usedDocumentCount)
			.value("latencyMs", latency.toMillis())
			.value("outcome", outcome);
		transactionTemplate.executeWithoutResult(status -> auditLogger.record(
			actor, AuditAction.AI_KB_QA_REQUESTED, AuditTargetType.USER, actor.userId(), changes));
	}
}