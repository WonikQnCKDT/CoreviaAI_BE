package org.wonik.global.audit;

/**
 * 감사 로그 행위 종류(NFR-07). 값이 늘어도 마이그레이션이 필요 없도록 DB CHECK 제약 없이 이름 그대로 저장한다.
 * 다운로드·AI 요청·AI 제안 승인 등은 해당 기능에서 감사 로그를 도입할 때 추가한다.
 * 저장된 감사 로그를 계속 읽을 수 있도록, 기능이 없어져도 값은 지우지 않는다(지운 기능의 값은 주석으로 표시).
 */
public enum AuditAction {
	USER_CREATED,
	USER_LANGUAGE_CHANGED,
	/** 계정 신청(FR-ADM-10). 신청자는 아직 사용자가 아니라 actor는 비어 있고 IP만 남긴다. */
	ACCOUNT_REQUEST_SUBMITTED,
	/** 계정 신청 승인. 같은 트랜잭션에서 사용자 생성·활성화도 기록한다. */
	ACCOUNT_REQUEST_APPROVED,
	/** 계정 신청 반려. 사유는 신청 행과 이 로그에만 남긴다. */
	ACCOUNT_REQUEST_REJECTED,
	USER_PROFILE_CHANGED,
	USER_ROLE_CHANGED,
	/** 시스템 역할과 중첩 가능한 추가 역할 지정·해제(FR-ADM-13). */
	USER_ADDITIONAL_ROLES_CHANGED,
	USER_ACTIVATED,
	USER_DEACTIVATED,
	/** 폐지: 프로젝트 생성 권한 부여(최종안에서 생성 권한 제한 폐지). 기존 로그 조회용. */
	PROJECT_CREATION_GRANTED,
	/** 폐지: 프로젝트 생성 권한 회수. 기존 로그 조회용. */
	PROJECT_CREATION_REVOKED,
	PASSWORD_RESET,
	PROJECT_CREATED,
	/** 프로젝트 템플릿 기본값 변경(FR-PRJ-09). 이후 생성되는 프로젝트에만 적용된다. */
	PROJECT_TEMPLATE_CHANGED,
	PROJECT_TEMPLATE_CREATED,
	/** 생성 후 프로젝트 설정 변경(FR-PRJ-14). 변경 전후 값은 project_setting_histories에 남긴다. */
	PROJECT_SETTINGS_CHANGED,
	PROJECT_MEMBER_INVITED,
	PROJECT_MEMBER_ROLE_CHANGED,
	PROJECT_MEMBER_REMOVED,
	PROJECT_PM_ADDED,
	PROJECT_PM_RELEASED,
	/** 폐지: 단일 PM 위임(최종안에서 복수 PM 추가·해제로 대체). 기존 로그 조회용. */
	PROJECT_PM_DELEGATED,
	PROJECT_PM_REASSIGNED,
	PROJECT_PHASE_CREATED,
	PROJECT_PHASE_RENAMED,
	PROJECT_PHASE_REORDERED,
	PROJECT_PHASE_DELETED,
	PROJECT_PHASE_STARTED,
	PROJECT_PHASE_COMPLETED,
	PROJECT_PHASE_GATE_DECIDED,
	DEPARTMENT_CREATED,
	DEPARTMENT_CHANGED,
	DEPARTMENT_ACTIVATED,
	DEPARTMENT_DEACTIVATED,
	AI_WORKLOG_SUMMARY_REQUESTED,
	AI_WBS_DRAFT_REQUESTED,
	AI_WBS_DRAFT_APPLIED,
	/** AI 회의록 정리 초안 요청(FR-DOC-02). 회의록 텍스트는 기록하지 않고 길이만 남긴다. */
	AI_MEETING_SUMMARY_REQUESTED,
	/** AI 지식 허브 질문 응답 요청(FR-KB-03). 질문 내용은 기록하지 않고 길이와 건수만 남긴다. 대상은 요청한 사용자. */
	AI_KB_QA_REQUESTED,
	AI_NOTE_SUMMARY_REQUESTED,
	/** 챗봇 질문 한 건(SCRUM-203). 질문 원문은 남기지 않고 길이와 결과 종류만 남긴다. */
	AI_ASSISTANT_REQUESTED,
	/** 챗봇 도구 호출(SCRUM-203). 도구 이름·인자 길이·결과 길이만 남기고 원문은 남기지 않는다. */
	AI_ASSISTANT_TOOL_CALLED,
	/** 챗봇 저장 제안 승인. 저장된 노트 ID만 남긴다. */
	AI_ASSISTANT_ACTION_CONFIRMED,
	/** 챗봇 저장 제안 거절. 본문은 바꾸지 않는다. */
	AI_ASSISTANT_ACTION_REJECTED,
	/** AI 업무 구체화 초안 요청(FR-TSK-11). 프롬프트와 초안 본문은 남기지 않고 taskId만 남긴다. */
	AI_TASK_ELABORATION_REQUESTED,
	/** AI 업무 구체화 초안 수락. 반영한 필드 이름만 남긴다. */
	AI_TASK_ELABORATION_ACCEPTED,
	/** AI 업무 구체화 초안 거절. 업무 값은 바꾸지 않는다. */
	AI_TASK_ELABORATION_REJECTED,
	PERSONAL_TODO_DELETED,
	CODE_CHANGED,
	I18N_LABEL_CREATED,
	I18N_LABEL_CHANGED,
	/** WBS 작업·하위작업 삭제(FR-WBS-01, 데이터 삭제 감사). 생성·수정 이력은 업무 변경 이력(FR-TSK-01)이 맡는다. */
	WBS_TASK_DELETED,
	/** 마일스톤 삭제(FR-WBS-04, 데이터 삭제 감사). 연결 작업 정보(milestone_tasks)도 함께 지운다. */
	MILESTONE_DELETED,
	/** 회의록과 하위 참석자·결정사항·액션아이템 삭제(FR-DOC-01, 데이터 삭제 감사). */
	MEETING_DELETED,
	/** 칸반 컬럼 추가(FR-TSK-02, 프로젝트 설정 변경 감사). */
	BOARD_COLUMN_CREATED,
	/** 칸반 컬럼 이름·WIP 한도 변경. */
	BOARD_COLUMN_CHANGED,
	/** 칸반 컬럼 순서 변경. 대상은 프로젝트. */
	BOARD_COLUMNS_REORDERED,
	/** 칸반 컬럼 삭제(데이터 삭제 감사). 카드가 있는 컬럼은 지울 수 없다. */
	BOARD_COLUMN_DELETED,
	/** 프로젝트 기본 정보(기간·부서·공개 범위) 변경(FR-PRJ-14, SCRUM-139). 변경 전·후 값을 남긴다. */
	PROJECT_BASIC_INFO_CHANGED,
	/** 프로젝트 액터 배정(PM·업무 주관자·개발자·QA 등) 변경(SCRUM-139). 변경 전·후 액터 목록을 남긴다. */
	PROJECT_ACTOR_PERMISSION_CHANGED,
	/** 프로젝트 파일 업로드(FR-DOC-09, NFR-07). 파일명·내용은 남기지 않고 파일 ID와 크기만 남긴다. */
	FILE_UPLOADED,
	/** 프로젝트 파일 다운로드(FR-DOC-09, NFR-07). */
	FILE_DOWNLOADED,
	/** 프로젝트 파일 삭제(FR-DOC-09, 데이터 삭제 감사). */
	FILE_DELETED,
	/** 파일 폴더 삭제(SCRUM-207, 데이터 삭제 감사). 안의 파일은 폴더 없음으로 옮기고 옮긴 파일 수를 남긴다. */
	FILE_FOLDER_DELETED,
	/** 파일 복사(SCRUM-207). 원본 내용을 읽는 행위라 다운로드에 준해 원본 공간·ID를 남긴다. 파일명은 남기지 않는다. */
	FILE_COPIED,
	/** 개인 노트 공유 추가(FR-PSN-05). 대상 종류와 대상 ID를 남긴다. */
	NOTE_SHARE_ADDED,
	/** 개인 노트 공유 해제(FR-PSN-05). */
	NOTE_SHARE_REMOVED,
	/** 프로젝트 노트 폴더 이름 변경(FR-PSN-05). */
	PROJECT_NOTE_FOLDER_RENAMED,
	/** 프로젝트 노트 폴더 삭제(FR-PSN-05, 데이터 삭제 감사). */
	PROJECT_NOTE_FOLDER_DELETED,
	PROJECT_INACTIVITY_WARNING_SENT,
	PROJECT_ARCHIVED,
	PROJECT_RESTORED,
	PROJECT_DELETE_WARNING_SENT,
	PROJECT_DELETED,
	PROJECT_SOFT_DELETED,
	/** PM의 프로젝트 완료·다시 진행(SCRUM-133). 상태 전·후 값만 남긴다. */
	PROJECT_COMPLETED,
	PROJECT_REOPENED,
	/** 전사 운영 임계값·비활동 기준 변경(FR-ADM-03). */
	OPERATIONAL_RISK_SETTINGS_CHANGED,
	/** 산출물 등록(FR-DOC-05). 설명 본문은 남기지 않는다. */
	DELIVERABLE_REGISTERED,
	/** 산출물 새 버전 추가. 이전 버전은 유지한다. */
	DELIVERABLE_VERSION_ADDED,
	/** 산출물 승인 요청. 의견 본문은 남기지 않는다. */
	DELIVERABLE_APPROVAL_REQUESTED,
	/** 산출물 승인 또는 반려. */
	DELIVERABLE_APPROVAL_DECIDED,
	/** 산출물 승인 요청 취소. */
	DELIVERABLE_APPROVAL_CANCELLED,
	/** AI 주간 리포트 초안 요청(FR-RPT-01). 초안 본문과 업무일지 원문은 남기지 않는다. */
	AI_WEEKLY_REPORT_REQUESTED
}
