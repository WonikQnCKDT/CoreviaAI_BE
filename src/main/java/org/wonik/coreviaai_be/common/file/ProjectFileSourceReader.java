package org.wonik.coreviaai_be.common.file;

/**
 * 프로젝트 파일을 복사 원본으로 읽는 계약. 구현은 project 도메인에 있고, 개인 파일 도메인은 이 인터페이스만 쓴다
 * (두 도메인이 서로 import하지 않게 한다).
 */
public interface ProjectFileSourceReader {

	/**
	 * 다운로드와 같은 판정(공개 범위 404 → 멤버 403 → FILE 기능 404 → 파일 404)을 하고 원본을 돌려준다.
	 * 시스템 관리자는 프로젝트 데이터를 볼 수 없어 404 PROJECT_NOT_FOUND.
	 */
	CopySourceFile readProjectFile(Long userId, Long projectId, Long fileId);
}
