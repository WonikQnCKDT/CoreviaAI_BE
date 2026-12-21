package org.wonik.coreviaai_be.domain.feature.wbs.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.AiDraft;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftFeature;
import org.wonik.coreviaai_be.domain.ai.aidraft.service.AiDraftRecorder;
import org.wonik.coreviaai_be.domain.feature.wbs.client.WbsDraftAiClient;
import org.wonik.coreviaai_be.domain.feature.wbs.drafttoken.DraftTokenOwner;
import org.wonik.coreviaai_be.domain.feature.wbs.drafttoken.WbsAiDraftProperties;
import org.wonik.coreviaai_be.domain.feature.wbs.drafttoken.WbsDraftTokenStore;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.WbsDraftContext;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.GeneratedWbsDraft;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.WbsDraftProposal;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * AI WBS 초안 생성(FR-PRJ-07). AI 결과는 ai_drafts에 DRAFT로 기록하고, WBS 테이블은 PM이 승인해 반영할 때만 바꾼다
 * (NFR-08 사람 승인).
 * <p>
 * 흐름: 입력 조회·권한 확인(읽기 트랜잭션) → 같은 입력의 최근 DRAFT가 있으면 그것을 돌려줌(AI 호출 없음) →
 * 없으면 AI 호출(트랜잭션 밖) → ai_drafts 기록(자체 트랜잭션) → 반영 토큰 발급 → 감사 로그(AI 요청, NFR-07).
 * AI 호출이 실패하면 ai_drafts에 FAILED로, 감사 로그에 실패 코드를 남긴다.
 * <p>
 * 재사용은 FE가 타임아웃으로 끊긴 뒤 같은 요청을 다시 보내는 경우를 위한 것이다. 서버는 타임아웃과 무관하게 생성을 끝까지 마치므로
 * 저장된 초안이 있다. 재사용 조건은 같은 요청자·프로젝트·입력 지문, DRAFT 상태, reuse-window 안의 생성이다.
 * 동시에 같은 요청이 두 번 오면 둘 다 AI를 부른다(진행 중 요청 공유는 하지 않는다).
 * 요청 원문은 길고 민감할 수 있어 어디에도 저장하지 않고 감사 로그에 길이와 첨부 개수만 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(WbsAiDraftProperties.class)
public class WbsDraftGenerationService {

	private static final String OUTCOME_SUCCESS = "SUCCESS";
	private static final String OUTCOME_REUSED = "REUSED";

	private final WbsDraftContextReader contextReader;
	private final WbsDraftAiClient aiClient;
	private final AiDraftRecorder aiDraftRecorder;
	private final WbsDraftTokenStore tokenStore;
	private final WbsAiDraftProperties properties;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	public GeneratedWbsDraft generate(final AuditActor actor, final Long projectId, final GenerateWbsDraftCommand command) {
		final WbsDraftContext context = contextReader.read(actor.userId(), projectId, command);
		final Instant startedAt = clock.instant();
		final String inputHash = WbsDraftInputFingerprint.of(command, context.notes());
		final Optional<GeneratedWbsDraft> reused = reuseRecentDraft(actor, projectId, command, inputHash, startedAt);
		if (reused.isPresent()) {
			return reused.get();
		}
		final WbsDraftProposal proposal;
		try {
			proposal = aiClient.generate(context);
		} catch (final CustomException e) {
			recordFailedRequest(actor, projectId, command, e, Duration.between(startedAt, clock.instant()));
			throw e;
		}
		final Long aiDraftId = aiDraftRecorder.recordDraft(AiDraftFeature.WBS_DRAFT, projectId, actor.userId(), proposal,
			Duration.between(startedAt, clock.instant()), inputHash);
		return issue(actor, projectId, command, aiDraftId, proposal, OUTCOME_SUCCESS);
	}

	/**
	 * 같은 요청자가 같은 입력으로 reuse-window 안에 만든 DRAFT 초안을 돌려준다. 저장된 초안을 그대로 읽으므로 AI를 부르지 않는다.
	 * 저장된 내용을 읽지 못하면 재사용하지 않고 새로 생성한다. 권한 확인은 재사용 전에 이미 끝났다.
	 */
	private Optional<GeneratedWbsDraft> reuseRecentDraft(
		final AuditActor actor,
		final Long projectId,
		final GenerateWbsDraftCommand command,
		final String inputHash,
		final Instant now
	) {
		final Optional<AiDraft> candidate = aiDraftRecorder.findReusableDraft(AiDraftFeature.WBS_DRAFT, projectId,
			actor.userId(), inputHash, now.minus(properties.reuseWindow()));
		if (candidate.isEmpty() || candidate.get().getOutput() == null) {
			return Optional.empty();
		}
		final AiDraft draft = candidate.get();
		final WbsDraftProposal proposal;
		try {
			proposal = jsonMapper.readValue(draft.getOutput(), WbsDraftProposal.class);
		} catch (final JacksonException e) {
			log.warn("재사용할 AI 초안을 읽지 못해 새로 생성합니다: aiDraftId={}", draft.getId(), e);
			return Optional.empty();
		}
		return Optional.of(issue(actor, projectId, command, draft.getId(), proposal, OUTCOME_REUSED));
	}

	/** 반영 토큰을 새로 발급하고 감사 로그를 남긴 뒤 응답 값을 만든다. 재사용과 새 생성이 같은 방식으로 응답한다. */
	private GeneratedWbsDraft issue(
		final AuditActor actor,
		final Long projectId,
		final GenerateWbsDraftCommand command,
		final Long aiDraftId,
		final WbsDraftProposal proposal,
		final String outcome
	) {
		final String draftToken = UUID.randomUUID().toString();
		tokenStore.issue(draftToken, new DraftTokenOwner(projectId, actor.userId(), aiDraftId));
		recordRequest(actor, projectId, command, outcome, proposal, aiDraftId);
		return new GeneratedWbsDraft(draftToken, clock.instant().plus(properties.tokenTtl()), proposal);
	}

	/**
	 * ai_drafts(FAILED)와 감사 로그를 각각 남긴다. 한쪽 기록이 실패해도 다른 쪽은 남기고,
	 * 사용자에게는 원래 AI 오류(503·504 등)를 돌려준다.
	 */
	private void recordFailedRequest(
		final AuditActor actor,
		final Long projectId,
		final GenerateWbsDraftCommand command,
		final CustomException failure,
		final Duration latency
	) {
		Long aiDraftId = null;
		try {
			aiDraftId = aiDraftRecorder.recordFailure(AiDraftFeature.WBS_DRAFT, projectId, actor.userId(), latency);
		} catch (final RuntimeException recordFailure) {
			log.error("AI 초안 생성 실패를 ai_drafts에 남기지 못했습니다: projectId={}", projectId, recordFailure);
		}
		try {
			recordRequest(actor, projectId, command, failure.getErrorCode().name(), null, aiDraftId);
		} catch (final RuntimeException auditFailure) {
			log.error("AI 초안 생성 실패를 감사 로그에 남기지 못했습니다: projectId={}", projectId, auditFailure);
		}
	}

	private void recordRequest(
		final AuditActor actor,
		final Long projectId,
		final GenerateWbsDraftCommand command,
		final String outcome,
		final WbsDraftProposal proposal,
		final Long aiDraftId
	) {
		final AuditChanges changes = AuditChanges.create()
			.value("aiDraftId", aiDraftId)
			.value("purposeLength", lengthOf(command.projectPurpose()))
			.value("requirementsLength", lengthOf(command.requirementsText()))
			.value("noteCount", command.noteIds().size())
			.value("knowledgeCount", command.knowledgeIds().size())
			.value("companyCount", command.companyNoteIds().size())
			.value("outcome", outcome);
		if (proposal != null) {
			changes.value("proposedTaskCount", proposal.taskCount())
				.value("proposedSubtaskCount", proposal.subtaskCount())
				.value("proposedMilestoneCount", proposal.milestones().size())
				.value("feasibility", proposal.feasibility() == null ? null : proposal.feasibility().status());
		}
		transactionTemplate.executeWithoutResult(status -> auditLogger.record(
			actor, AuditAction.AI_WBS_DRAFT_REQUESTED, AuditTargetType.PROJECT, projectId, changes));
	}

	private static int lengthOf(final String value) {
		return value == null ? 0 : value.length();
	}
}
