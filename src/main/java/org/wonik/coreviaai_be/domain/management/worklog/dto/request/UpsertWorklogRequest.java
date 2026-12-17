package org.wonik.coreviaai_be.domain.management.worklog.dto.request;

import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 업무일지 저장 요청. 날짜는 경로에서 받는다. content를 비우면 내용이 없는 업무일지가 된다.
 * projectId를 주면 프로젝트 노트로 저장하며(NOTE 기능 활성 + 본인이 멤버), 비우면 개인 노트다.
 */
public record UpsertWorklogRequest(@Size(max = Worklog.CONTENT_MAX_LENGTH) String content,
	@Positive Long projectId) {

	@Override
	public String toString() {
		return "UpsertWorklogRequest[redacted]";
	}
}
