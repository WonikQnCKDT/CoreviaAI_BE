package org.wonik.coreviaai_be.domain.management.worklog.service.result;

import java.time.Instant;
import java.time.LocalDate;

import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;

/** PM에게 보여 주는 프로젝트 노트 업무일지 원문. 작성자 ID와 날짜·내용·수정 시각만 담는다. */
public record ProjectNoteWorklogResult(Long userId, LocalDate logDate, String content, Instant updatedAt) {

	public static ProjectNoteWorklogResult from(final Worklog worklog) {
		return new ProjectNoteWorklogResult(worklog.getUserId(), worklog.getLogDate(), worklog.getContent(),
			worklog.getUpdatedAt());
	}
}
