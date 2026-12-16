package org.wonik.coreviaai_be.common.file;

import java.util.UUID;

/**
 * 파일 복사 요청 본문(SCRUM-207, Confluence 08·06-4). 형식 검사는 {@link FileCopyCommand#from}이 한다.
 * 명세 판정 순서상 권한 확인이 본문 형식(400)보다 먼저라 Bean Validation을 걸지 않는다. space도 문자열로 받아 서비스에서 본다.
 */
public record FileCopyRequest(UUID requestId, Source source, Long folderId) {

	/** 원본. space=PROJECT면 projectId가 필요하고, PERSONAL이면 projectId를 보내지 않는다. */
	public record Source(String space, Long projectId, Long fileId) {
	}
}
