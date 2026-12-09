package org.wonik.aiserver.domain.task;

import java.util.List;

/** 업무 구체화에 넘기는 입력. 회의록은 액션아이템이 그 업무를 가리킬 때만 붙인다. */
public record TaskElaborationSource(
	String title,
	String description,
	String completionCriteria,
	List<MeetingText> meetings
) {

	public record MeetingText(String title, String content) {
	}
}
