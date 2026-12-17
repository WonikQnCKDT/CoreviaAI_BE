package org.wonik.coreviaai_be.domain.feature.projectcalendar.entity;

import java.time.Instant;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 프로젝트에 직접 등록한 일정. 수정·삭제는 권한 정책이 정해지기 전까지 없다. */
@Getter
@Entity
@Table(name = "project_calendar_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectCalendarEvent extends BaseTimeEntity {

	public static final int TITLE_MAX_LENGTH = 200;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private Long projectId;

	@Column(nullable = false, length = TITLE_MAX_LENGTH)
	private String title;

	@Column(name = "start_at", nullable = false, updatable = false)
	private Instant startAt;

	@Column(name = "end_at", nullable = false, updatable = false)
	private Instant endAt;

	@Column(name = "all_day", nullable = false, updatable = false)
	private boolean allDay;

	@Column(name = "created_by", nullable = false, updatable = false)
	private Long createdBy;

	public static ProjectCalendarEvent create(
		final Long projectId,
		final Long createdBy,
		final String title,
		final Instant startAt,
		final Instant endAt,
		final boolean allDay
	) {
		final ProjectCalendarEvent event = new ProjectCalendarEvent();
		event.projectId = projectId;
		event.createdBy = createdBy;
		event.title = title;
		event.startAt = startAt;
		event.endAt = endAt;
		event.allDay = allDay;
		return event;
	}
}
