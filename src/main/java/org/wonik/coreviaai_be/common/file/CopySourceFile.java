package org.wonik.coreviaai_be.common.file;

/** 복사 원본의 메타데이터와 저장 키. 저장 키는 서버 안에서만 쓰고 응답·감사 로그에 내보내지 않는다. */
public record CopySourceFile(String originalName, String contentType, long sizeBytes, String storageKey) {
}
