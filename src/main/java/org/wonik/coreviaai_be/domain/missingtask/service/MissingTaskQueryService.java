package org.wonik.coreviaai_be.domain.missingtask.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.missingtask.dto.MissingTaskResponse;
import org.wonik.coreviaai_be.domain.missingtask.entity.MissingTaskFinding;
import org.wonik.coreviaai_be.domain.missingtask.repository.MissingTaskFindingRepository;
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
		return CursorPage.of(fetched, page.size(), MissingTaskFinding::getId).map(MissingTaskResponse::from);
	}
}
