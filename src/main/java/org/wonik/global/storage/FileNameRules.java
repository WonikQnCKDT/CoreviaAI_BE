package org.wonik.global.storage;

import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 업로드 파일의 표시 이름·Content-Type·폴더 이름 규칙. 프로젝트 파일(FR-DOC-09)과 개인 파일(SCRUM-206)이 같은 규칙을 쓴다.
 * 표시 이름은 화면 표시와 다운로드 파일명에만 쓰고 저장 경로에는 쓰지 않는다(저장 키는 FileStorage가 만든다).
 */
public final class FileNameRules {

	public static final String DEFAULT_FILE_NAME = "file";
	public static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";
	private static final int NAME_MAX_LENGTH = 255;
	private static final int CONTENT_TYPE_MAX_LENGTH = 100;
	private static final int FOLDER_NAME_MAX_LENGTH = 100;

	private FileNameRules() {
	}

	/** 경로 구분자 앞부분과 제어 문자를 걷어낸 표시용 파일명. 비면 "file", 255자를 넘으면 자른다. */
	public static String displayName(final String raw) {
		final String source = raw == null ? "" : raw;
		final String base = source.substring(Math.max(source.lastIndexOf('/'), source.lastIndexOf('\\')) + 1);
		final String cleaned = base.replaceAll("\\p{Cntrl}", "").strip();
		if (cleaned.isEmpty()) {
			return DEFAULT_FILE_NAME;
		}
		return cleaned.length() > NAME_MAX_LENGTH ? cleaned.substring(0, NAME_MAX_LENGTH) : cleaned;
	}

	/** 파라미터를 뺀 type/subtype. 형식이 잘못됐거나 너무 길면 application/octet-stream이다. */
	public static String contentType(final String raw) {
		if (raw == null || raw.isBlank()) {
			return DEFAULT_CONTENT_TYPE;
		}
		try {
			final MediaType parsed = MediaType.parseMediaType(raw);
			final String type = parsed.getType() + "/" + parsed.getSubtype();
			return type.length() > CONTENT_TYPE_MAX_LENGTH ? DEFAULT_CONTENT_TYPE : type;
		} catch (final InvalidMediaTypeException e) {
			return DEFAULT_CONTENT_TYPE;
		}
	}

	/** 앞뒤 공백을 지운 폴더 이름. 비었거나 100자를 넘거나 경로 구분자가 있으면 INVALID_FILE_FOLDER. */
	public static String folderName(final String raw) {
		final String name = raw == null ? "" : raw.strip();
		if (name.isEmpty() || name.length() > FOLDER_NAME_MAX_LENGTH || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
			throw new CustomException(ErrorCode.INVALID_FILE_FOLDER);
		}
		return name;
	}
}
