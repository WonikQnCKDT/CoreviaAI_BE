package org.wonik.coreviaai_be.domain.feature.meeting.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.api.MeetingSummaryGenerator;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftFeature;
import org.wonik.coreviaai_be.domain.ai.aidraft.service.AiDraftRecorder;
import org.wonik.coreviaai_be.domain.feature.meeting.policy.MeetingAccessPolicy;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 회의록 AI 정리(FR-DOC-02). 프로젝트 멤버만 요청할 수 있고, 결과는 ai_drafts에 DRAFT로만 남는다.
 * 회의록(meetings) 테이블은 바꾸지 않는다(사람이 확인해 저장할 때만 저장).
 * <p>
 * 흐름: 권한 확인 → AI 호출(트랜잭션 밖) → ai_drafts 기록 → 감사 로그(NFR-07).
 * 회의록 원문은 감사 로그와 어디에도 저장하지 않고 길이만 남긴다. 담당자 후보는 프로젝트 멤버로 한정한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MeetingAiDraftService {

	/** 날짜 기준(상대 기한 해석)은 업무 시간대(Asia/Seoul)의 날짜로 한다. */
	static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private static final String OUTCOME_SUCCESS = "SUCCESS";

	private final MeetingAccessPolicy accessPolicy;
	private final ProjectMemberRepository memberRepository;
	private final UserRepository userRepository;
	private final MeetingSummaryGenerator generator;
	private final AiDraftRecorder aiDraftRecorder;
	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	public Result generate(final AuditActor actor, final Long projectId, final String title, final Instant heldAt,
		final String meetingText) {
		accessPolicy.getWritableProject(actor.userId(), projectId);
		final AiMeetingSummaryRequest request = new AiMeetingSummaryRequest(projectId, title,
			heldDate(heldAt), meetingText, members(projectId));
		final Instant startedAt = clock.instant();
		final AiMeetingSummaryResult result;
		try {
			result = generator.summarize(request);
		} catch (final CustomException failure) {
			recordFailedRequest(actor, projectId, title, meetingText, failure,
				Duration.between(startedAt, clock.instant()));
			throw failure;
		}
		final Duration latency = Duration.between(startedAt, clock.instant());
		final Long aiDraftId = aiDraftRecorder.recordDraft(AiDraftFeature.MEETING_SUMMARY, projectId,
			actor.userId(), result, latency);
		recordRequest(actor, projectId, title, meetingText, OUTCOME_SUCCESS, result, aiDraftId);
		return new Result(aiDraftId, result);
	}

	private List<AiMeetingMember> members(final Long projectId) {
		final List<Long> userIds = memberRepository.findAllByProjectIdOrderById(projectId).stream()
			.map(ProjectMember::getUserId).toList();
		final Map<Long, String> names = userRepository.findAllById(userIds).stream()
			.collect(Collectors.toMap(User::getId, User::getName, (first, second) -> first));
		return userIds.stream().filter(names::containsKey)
			.map(userId -> new AiMeetingMember(userId, names.get(userId))).toList();
	}

	static LocalDate heldDate(final Instant heldAt) {
		return heldAt.atZone(BUSINESS_ZONE).toLocalDate();
	}

	/**
	 * ai_drafts(FAILED)와 감사 로그를 각각 남긴다. 한쪽 기록이 실패해도 다른 쪽은 남기고,
	 * 사용자에게는 원래 AI 오류(502·503·504)를 돌려준다.
	 */
	private void recordFailedRequest(final AuditActor actor, final Long projectId, final String title,
		final String meetingText, final CustomException failure, final Duration latency) {
		Long aiDraftId = null;
		try {
			aiDraftId = aiDraftRecorder.recordFailure(AiDraftFeature.MEETING_SUMMARY, projectId, actor.userId(), latency);
		} catch (final RuntimeException recordFailure) {
			log.error("회의록 AI 정리 실패를 ai_drafts에 남기지 못했습니다: projectId={}", projectId, recordFailure);
		}
		try {
			recordRequest(actor, projectId, title, meetingText, failure.getErrorCode().name(), null, aiDraftId);
		} catch (final RuntimeException auditFailure) {
			log.error("회의록 AI 정리 실패를 감사 로그에 남기지 못했습니다: projectId={}", projectId, auditFailure);
		}
	}

	private void recordRequest(final AuditActor actor, final Long projectId, final String title,
		final String meetingText, final String outcome, final AiMeetingSummaryResult result, final Long aiDraftId) {
		final AuditChanges changes = AuditChanges.create()
			.value("aiDraftId", aiDraftId)
			.value("titleLength", title == null ? 0 : title.length())
			.value("meetingTextLength", meetingText == null ? 0 : meetingText.length())
			.value("outcome", outcome);
		if (result != null) {
			changes.value("proposedDecisionCount", result.decisions().size())
				.value("proposedActionItemCount", result.actionItems().size());
		}
		transactionTemplate.executeWithoutResult(status -> auditLogger.record(
			actor, AuditAction.AI_MEETING_SUMMARY_REQUESTED, AuditTargetType.PROJECT, projectId, changes));
	}

	/** AI 초안과 ai_drafts 기록 ID. */
	public record Result(Long aiDraftId, AiMeetingSummaryResult summary) {
	}
}
