package org.wonik.coreviaai_be.domain.project.entity.type;

/**
 * 프로젝트 진행 상태. 생성 직후는 PLANNED이다. PM의 완료(COMPLETED)·다시 진행(IN_PROGRESS) 전환만 API가 있다(SCRUM-133).
 * 명세에 상태 값 정의가 없어 팀 확정 전 초안이다(목록 필터 기준, FR-PRJ-01).
 */
public enum ProjectStatus {
	PLANNED,
	IN_PROGRESS,
	ON_HOLD,
	COMPLETED,
	CANCELLED
}
