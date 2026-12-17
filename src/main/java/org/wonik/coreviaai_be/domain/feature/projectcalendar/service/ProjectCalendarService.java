package org.wonik.coreviaai_be.domain.feature.projectcalendar.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.entity.ProjectCalendarEvent;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.repository.ProjectCalendarEventRepository;
import org.wonik.coreviaai_be.domain.feature.projectcalendar.service.result.ProjectCalendarItem;
import org.wonik.coreviaai_be.domain.personal.schedule.policy.SchedulePolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;
import org.wonik.global.common.time.QueryRangePolicy;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 캘린더(FR-PRJ-06). 볼 수 있는 프로젝트의 멤버만 등록·조회한다.
 * 기능이 꺼지면 접근만 막고 일정 행은 남긴다. 수정·삭제는 권한 정책이 정해진 뒤에 연다.
 */
@Service
@RequiredArgsConstructor
public class ProjectCalendarService {

	static final String EVENT = "EVENT";
	static final String TASK = "TASK";

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectCalendarEventRepository eventRepository;
	private final WbsTaskRepository taskRepository;

	@Transactional(readOnly = true)
	public List<ProjectCalendarItem> find(final Long userId, final Long projectId, final Instant from, final Instant to) {
		QueryRangePolicy.requireInstantRange(from, to);
		accessPolicy.getVisibleProject(userId, projectId);
		requireFeature(projectId);
		final List<ProjectCalendarItem> items = new ArrayList<>();
		for (final ProjectCalendarEvent event : eventRepository.findOverlapping(projectId, from, to)) {
			items.add(new ProjectCalendarItem(
				EVENT, event.getId(), event.getTitle(), event.getStartAt(), event.getEndAt(), event.isAllDay()));
		}
		final LocalDate rangeStart = LocalDate.ofInstant(from, BusinessCalendar.ZONE);
		final LocalDate rangeEnd = exclusiveEndDate(to);
		for (final WbsTask task : taskRepository.findInDateWindow(projectId, rangeStart, rangeEnd)) {
			final Instant startAt = startOfDay(task.getStartDate());
			final Instant endAt = startOfDay(task.getEndDate().plusDays(1));
			if (startAt.isBefore(to) && endAt.isAfter(from)) {
				items.add(new ProjectCalendarItem(TASK, task.getId(), task.getName(), startAt, endAt, true));
			}
		}
		items.sort(Comparator.comparing(ProjectCalendarItem::startAt)
			.thenComparing(ProjectCalendarItem::source)
			.thenComparingLong(ProjectCalendarItem::id));
		return List.copyOf(items);
	}

	@Transactional
	public ProjectCalendarItem create(
		final Long userId,
		final Long projectId,
		final String title,
		final Instant startAt,
		final Instant endAt,
		final boolean allDay
	) {
		accessPolicy.getVisibleProject(userId, projectId);
		actionGate.require(userId, projectId, ProjectAction.CALENDAR_EDIT);
		requireFeature(projectId);
		SchedulePolicy.validatePeriod(startAt, endAt);
		final ProjectCalendarEvent saved = eventRepository.save(
			ProjectCalendarEvent.create(projectId, userId, title, startAt, endAt, allDay));
		return new ProjectCalendarItem(EVENT, saved.getId(), saved.getTitle(), saved.getStartAt(), saved.getEndAt(), saved.isAllDay());
	}

	private void requireFeature(final Long projectId) {
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.CALENDAR)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
	}

	/** to가 업무일 자정이면 그 날짜, 아니면 다음 날짜. 작업 시작일이 이 날짜보다 앞인 것만 후보로 읽는다. */
	private static LocalDate exclusiveEndDate(final Instant to) {
		final LocalDate date = LocalDate.ofInstant(to, BusinessCalendar.ZONE);
		final Instant midnight = startOfDay(date);
		return to.equals(midnight) ? date : date.plusDays(1);
	}

	private static Instant startOfDay(final LocalDate date) {
		return date.atStartOfDay(BusinessCalendar.ZONE).toInstant();
	}
}
