package org.wonik.coreviaai_be.domain.project.dto.response;

/**
 * 파일 메뉴 프로젝트 목록 항목(SCRUM-206). pm·canUpload는 화면 표시용이며, 실제 허용은 프로젝트 파일 API가 매번 다시 판정한다.
 */
public record FileMenuProjectResponse(Long projectId, String code, String name, boolean pm, boolean canUpload) {
}
