package org.wonik.coreviaai_be.domain.management.missingtask.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.ActionItemMeetingRef;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.ActionItemRepository;
import org.wonik.coreviaai_be.domain.management.missingtask.dto.MissingTaskResponse;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskFinding;
import org.wonik.coreviaai_be.domain.management.missingtask.entity.MissingTaskTargetType;
import org.wonik.coreviaai_be.domain.management.missingtask.repository.MissingTaskFindingRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.common.time.BusinessCalendar;

import lombok.RequiredArgsConstructor;

/**
 * 누락 의심 목록. 오늘 행이 없으면 조회 시점에 그 프로젝트만 다시 계산한다.
 * PM은 프로젝트 전체, 멤버는 본인 담당만. 담당자가 없는 액션아이템은 PM만 본다.
 */
@Service
@RequiredArgsConstructor
public class MissingTaskQueryService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final MissingTaskFindingRepository findingRepository;
	private final ActionItemRepository actionItemRepository;
	private final MissingTaskRefreshService refreshService;
	private final Clock clock;

	@Transactional
	public CursorPage<MissingTaskResponse> list(
		final Long userId,
		final Long projectId,
		final CursorPageRequest page
	) {
		accessPolicy.getVisibleProject(userId, projectId);
		final List<ProjectActor> actors = actionGate.actorsOf(userId, projectId);
		if (actors.isEmpty()) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		final LocalDate today = BusinessCalendar.today(clock);
		if (!findingRepository.existsByProjectIdAndDetectedOn(projectId, today)) {
			refreshService.refresh(projectId);
		}
		final Long assigneeFilter = actors.contains(ProjectActor.PM) ? null : userId;
		final List<MissingTaskFinding> fetched = findingRepository.findPage(
			projectId,
			today,
			assigneeFilter,
			page.cursorId(),
			page.fetchPageable()
		);
		final Map<Long, Long> meetingIds = meetingIdsOf(fetched);
		return CursorPage.of(fetched, page.size(), MissingTaskFinding::getId)
			.map(finding -> MissingTaskResponse.from(finding, meetingIdOf(finding, meetingIds)));
	}

	/** 업무 대상은 회의가 없다. 액션아이템만 조회 시점에 회의 id를 붙인다. */
	private Map<Long, Long> meetingIdsOf(final List<MissingTaskFinding> findings) {
		final List<Long> actionItemIds = findings.stream()
			.filter(finding -> finding.getTargetType() == MissingTaskTargetType.ACTION_ITEM)
			.map(MissingTaskFinding::getTargetId)
			.distinct()
			.toList();
		if (actionItemIds.isEmpty()) {
			return Map.of();
		}
		final Map<Long, Long> meetingIds = new HashMap<>();
		for (final ActionItemMeetingRef ref : actionItemRepository.findMeetingIdsByIdIn(actionItemIds)) {
			meetingIds.put(ref.id(), ref.meetingId());
		}
		return meetingIds;
	}

	private static Long meetingIdOf(final MissingTaskFinding finding, final Map<Long, Long> meetingIds) {
		if (finding.getTargetType() != MissingTaskTargetType.ACTION_ITEM) {
			return null;
		}
		return meetingIds.get(finding.getTargetId());
	}
}
