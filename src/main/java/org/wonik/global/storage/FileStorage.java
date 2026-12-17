package org.wonik.global.storage;

import java.io.IOException;
import java.io.InputStream;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 첨부·프로젝트 파일 저장소 인터페이스(NFR-21). 업로드·다운로드·삭제는 이 인터페이스만 거친다.
 * 저장 위치는 구현체와 설정값이 정하며, 호출자는 서버가 만든 저장 키만 다룬다.
 */
public interface FileStorage {

	/** 내용을 저장하고 저장 키를 돌려준다. 원본 파일명이나 사용자 입력 경로는 저장 키에 쓰지 않는다. */
	String save(InputStream content);

	/** 저장 키의 내용을 연다. 호출자가 스트림을 닫는다. 없는 키는 FILE_NOT_FOUND다. */
	InputStream open(String storageKey);

	/** 저장 키의 파일을 지운다. 이미 없어도 오류가 아니다. */
	void delete(String storageKey);

	/**
	 * 저장 키의 내용을 새 저장 키로 복사한다(SCRUM-207). 복호화한 내용을 새 키로 다시 저장하므로 원본 저장 파일을 공유하지 않는다.
	 * 원본을 닫다가 실패하면 FILE_STORAGE_ERROR다.
	 */
	default String copy(final String storageKey) {
		try (InputStream content = open(storageKey)) {
			return save(content);
		} catch (final IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
	}
}
