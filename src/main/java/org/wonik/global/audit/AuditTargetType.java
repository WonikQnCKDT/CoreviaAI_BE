package org.wonik.global.audit;

/**
 * 감사 대상 종류. audit_logs.target_id가 어느 테이블의 ID인지 나타낸다.
 */
public enum AuditTargetType {
	USER,
	/** 계정 신청(account_requests.id) */
	ACCOUNT_REQUEST,
	DEPARTMENT,
	PROJECT,
	/** 파일(files.id) */
	PROJECT_FILE,
	/** 개인 파일(user_files.id, SCRUM-206) */
	PERSONAL_FILE,
	/** 프로젝트 파일 폴더(file_folders.id, SCRUM-207) */
	FILE_FOLDER,
	/** 개인 파일 폴더(user_file_folders.id, SCRUM-207) */
	PERSONAL_FILE_FOLDER,
	/** 프로젝트 템플릿(project_templates.id) */
	PROJECT_TEMPLATE,
	PERSONAL_TODO,
	/** 공통 코드(codes.id) */
	CODE,
	/** 다국어 라벨(i18n_labels.id) */
	I18N_LABEL,
	/** WBS 작업·하위작업(wbs_tasks.id) */
	WBS_TASK,
	/** 마일스톤(milestones.id) */
	MILESTONE,
	/** 회의록(meetings.id) */
	MEETING,
	/** 칸반 보드 컬럼(board_columns.id) */
	BOARD_COLUMN,
	/** 개인 노트(notes.id) */
	NOTE,
	/** 개인 또는 프로젝트 노트 폴더(note_folders.id). */
	NOTE_FOLDER,
	/** 전사 운영 임계값 설정 singleton. */
	OPERATIONAL_SETTINGS
}
