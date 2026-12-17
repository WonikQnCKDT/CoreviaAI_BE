package org.wonik.coreviaai_be.domain.project.service.result;

/**
 * 요청한 사람 기준의 프로젝트 파일(목록·폴더 이동 결과). 즐겨찾기는 사람마다 달라 멱등 저장 응답인 ProjectFileResult에 넣지 않는다.
 */
public record ProjectFileItem(ProjectFileResult file, boolean favorite) {
}
