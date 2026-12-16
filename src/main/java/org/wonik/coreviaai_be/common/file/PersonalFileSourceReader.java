package org.wonik.coreviaai_be.common.file;

/** 개인 파일을 복사 원본으로 읽는 계약. 구현은 personalfile 도메인에 있다. */
public interface PersonalFileSourceReader {

	/** 요청한 사람 본인의 삭제되지 않은 파일만 읽는다. 남의·없는 파일은 같은 404 PERSONAL_FILE_NOT_FOUND. */
	CopySourceFile readOwnFile(Long ownerId, Long fileId);
}
