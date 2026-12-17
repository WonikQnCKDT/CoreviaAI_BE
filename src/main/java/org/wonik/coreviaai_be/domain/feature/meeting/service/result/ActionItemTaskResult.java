package org.wonik.coreviaai_be.domain.feature.meeting.service.result;

import java.util.List;

/**
 * 액션아이템 업무 전환 결과.
 *
 * @param warnings 참고 경고 목록(응답에만 쓰고 저장하지 않는다)
 */
public record ActionItemTaskResult(Long taskId, MeetingDetailResult meeting, List<String> warnings) {
}
