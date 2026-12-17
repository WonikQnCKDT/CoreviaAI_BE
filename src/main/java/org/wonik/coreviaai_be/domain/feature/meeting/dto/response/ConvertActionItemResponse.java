package org.wonik.coreviaai_be.domain.feature.meeting.dto.response;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.meeting.service.result.ActionItemTaskResult;

/**
 * @param taskId   새로 만든 업무 ID
 * @param meeting  전환 뒤의 회의록(version 증가 반영)
 * @param warnings 담당자 가용 인일 초과 등 참고 경고. 없으면 빈 목록
 */
public record ConvertActionItemResponse(Long taskId, MeetingDetailResponse meeting, List<String> warnings) {

	public static ConvertActionItemResponse from(final ActionItemTaskResult result) {
		return new ConvertActionItemResponse(result.taskId(), MeetingDetailResponse.from(result.meeting()),
			result.warnings());
	}
}
