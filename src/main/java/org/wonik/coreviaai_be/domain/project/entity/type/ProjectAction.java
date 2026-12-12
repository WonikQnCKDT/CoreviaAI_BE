package org.wonik.coreviaai_be.domain.project.entity.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 프로젝트에서 액터별 권한(ALL/OWN/NONE)을 정하는 행위(FR-PRJ-15, 요구사항 명세서 3.3 권한 매트릭스의 쓰기 행위).
 * <ul>
 *   <li>feature: 이 행위가 속한 기능 모듈. null이면 기능과 무관하게 항상 켜져 있다. 기능이 꺼져 있으면 권한과 무관하게 차단한다.</li>
 *   <li>pmRequired: PM 필수 권한. PM의 권한은 ALL로 고정되며 낮출 수 없다(PM 필수 권한 보호).</li>
 *   <li>pmOnly: PM 전용 행위. PM 외 액터에게는 NONE만 줄 수 있다.</li>
 * </ul>
 */
@Getter
@RequiredArgsConstructor
public enum ProjectAction {
	PERMISSION_MANAGE(null, true, true),
	MEMBER_MANAGE(null, true, true),
	PROJECT_SETTINGS(null, true, true),
	WBS_EDIT(ProjectFeature.WBS, true, false),
	MILESTONE_EDIT(ProjectFeature.WBS, true, false),
	TASK_EDIT(ProjectFeature.WBS, true, false),
	CALENDAR_EDIT(ProjectFeature.CALENDAR, true, false),
	ISSUE_WORKFLOW(ProjectFeature.ISSUE, true, false),
	KANBAN_MOVE(ProjectFeature.KANBAN, false, false),
	COMMENT_WRITE(ProjectFeature.KANBAN, false, false),
	MEETING_EDIT(ProjectFeature.MEETING, false, false),
	BOARD_POST(ProjectFeature.BOARD, false, false),
	DELIVERABLE_SUBMIT(ProjectFeature.DELIVERABLE, false, false),
	DELIVERABLE_REVIEW(ProjectFeature.DELIVERABLE, false, false),
	ISSUE_EDIT(ProjectFeature.ISSUE, false, false),
	FILE_UPLOAD(ProjectFeature.FILE, false, false),
	NOTE_EDIT(ProjectFeature.NOTE, true, false);

	private final ProjectFeature feature;
	private final boolean pmRequired;
	private final boolean pmOnly;
}
