package org.wonik.coreviaai_be.domain.feature.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.api.MeetingSummaryGenerator;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftFeature;
import org.wonik.coreviaai_be.domain.ai.aidraft.service.AiDraftRecorder;
import org.wonik.coreviaai_be.domain.feature.meeting.policy.MeetingAccessPolicy;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

class MeetingAiDraftServiceTest {

	private static final long PROJECT_ID = 7L;
	private static final AuditActor ACTOR = new AuditActor(12L, null);
	private static final String TEXT = "회의 내용";

	private final MeetingAccessPolicy accessPolicy = mock(MeetingAccessPolicy.class);
	private final ProjectMemberRepository memberRepository = mock(ProjectMemberRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final MeetingSummaryGenerator generator = mock(MeetingSummaryGenerator.class);
	private final AiDraftRecorder recorder = mock(AiDraftRecorder.class);
	private final AuditLogger auditLogger = mock(AuditLogger.class);
	private final MeetingAiDraftService service = new MeetingAiDraftService(accessPolicy, memberRepository,
		userRepository, generator, recorder, auditLogger, mock(TransactionTemplate.class), Clock.systemUTC());

	@Test
	void storesOnlyAsAiDraftAndPassesMembersAndSeoulDate() {
		final AiMeetingSummaryResult result = new AiMeetingSummaryResult("요약", List.of("결정"),
			List.of(new AiMeetingActionItem("작업", 20L, null)), List.of());
		givenMembers(12L, 20L);
		when(generator.summarize(any())).thenReturn(result);
		when(recorder.recordDraft(eq(AiDraftFeature.MEETING_SUMMARY), eq(PROJECT_ID), eq(12L), eq(result),
			any())).thenReturn(55L);

		// 2026-11-29T15:30Z 는 Asia/Seoul 기준 2026-11-30 00:30 이다.
		final var outcome = service.generate(ACTOR, PROJECT_ID, "주간 회의",
			Instant.parse("2026-11-29T15:30:00Z"), TEXT);

		assertThat(outcome.aiDraftId()).isEqualTo(55L);
		assertThat(outcome.summary()).isSameAs(result);
		verify(generator).summarize(new AiMeetingSummaryRequest(PROJECT_ID, "주간 회의", LocalDate.of(2026, 11, 30),
			TEXT, List.of(new AiMeetingMember(12L, "PM"), new AiMeetingMember(20L, "팀원"))));
	}

	@Test
	void nonMemberIsRejectedBeforeAnyAiCall() {
		when(accessPolicy.getWritableProject(12L, PROJECT_ID))
			.thenThrow(new CustomException(ErrorCode.MEETING_WRITE_FORBIDDEN));

		assertThatThrownBy(() -> service.generate(ACTOR, PROJECT_ID, "제목", Instant.EPOCH, TEXT))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.MEETING_WRITE_FORBIDDEN));
		verify(generator, never()).summarize(any());
		verify(recorder, never()).recordDraft(any(), any(), any(), any(), any());
	}

	@Test
	void aiFailureIsRecordedAsFailedDraftAndRethrown() {
		givenMembers(12L);
		when(generator.summarize(any())).thenThrow(new CustomException(ErrorCode.AI_TIMEOUT));
		when(recorder.recordFailure(eq(AiDraftFeature.MEETING_SUMMARY), eq(PROJECT_ID), eq(12L), any()))
			.thenReturn(56L);

		assertThatThrownBy(() -> service.generate(ACTOR, PROJECT_ID, "제목", Instant.EPOCH, TEXT))
			.isInstanceOfSatisfying(CustomException.class,
				ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
		verify(recorder, never()).recordDraft(any(), any(), any(), any(), any());
		verify(recorder).recordFailure(eq(AiDraftFeature.MEETING_SUMMARY), eq(PROJECT_ID), eq(12L), any());
	}

	private void givenMembers(final Long... userIds) {
		final List<ProjectMember> members = new ArrayList<>();
		final List<User> users = new ArrayList<>();
		for (final Long userId : userIds) {
			final ProjectMember member = mock(ProjectMember.class);
			when(member.getUserId()).thenReturn(userId);
			members.add(member);
			final User user = mock(User.class);
			when(user.getId()).thenReturn(userId);
			when(user.getName()).thenReturn(userId == 12L ? "PM" : userId == 20L ? "팀원" : "탈퇴자");
			users.add(user);
		}
		when(memberRepository.findAllByProjectIdOrderById(PROJECT_ID)).thenReturn(members);
		when(userRepository.findAllById(any())).thenReturn(users);
	}
}
