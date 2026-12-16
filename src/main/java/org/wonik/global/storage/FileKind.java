package org.wonik.global.storage;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 파일 종류(SCRUM-207, Confluence 08 '파일 종류' 표). 표시 파일명의 마지막 확장자로 대소문자 없이 판정한다.
 * 점이 없거나 점으로 끝나는 이름은 확장자가 없는 것으로 보고 OTHER다. FE 아이콘(fileKinds.ts)과 같은 표여야 하므로 함께 바꾼다.
 */
public enum FileKind {
	PDF("pdf"),
	EXCEL("xls", "xlsx", "csv"),
	WORD("doc", "docx"),
	PPT("ppt", "pptx"),
	HWP("hwp", "hwpx"),
	IMAGE("png", "jpg", "jpeg", "gif", "bmp", "webp", "svg"),
	ARCHIVE("zip", "7z", "rar", "tar", "gz"),
	/** 위에 없는 확장자와 확장자 없는 파일 */
	OTHER;

	private final List<String> extensions;

	FileKind(final String... extensions) {
		this.extensions = List.of(extensions);
	}

	/** 이 종류의 확장자(소문자). OTHER는 비어 있다. */
	public List<String> extensions() {
		return extensions;
	}

	/** OTHER가 아닌 종류의 확장자 전체. OTHER 판정(어느 것에도 해당하지 않음)에 쓴다. */
	public static List<String> knownExtensions() {
		return Arrays.stream(values()).flatMap(kind -> kind.extensions.stream()).toList();
	}

	/** 쿼리 값(소문자 이름)을 종류로 바꾼다. null·빈 값은 조건 없음(null), 모르는 값은 INVALID_FILE_LIST_QUERY. */
	public static FileKind fromQuery(final String raw) {
		if (raw == null || raw.isEmpty()) {
			return null;
		}
		for (final FileKind kind : values()) {
			if (kind.queryValue().equals(raw)) {
				return kind;
			}
		}
		throw new CustomException(ErrorCode.INVALID_FILE_LIST_QUERY);
	}

	/** API 쿼리·응답에 쓰는 이름(pdf, excel, ...). */
	public String queryValue() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** 표시 파일명의 종류. DB 조건(FileListSpecification)과 같은 규칙이다. */
	public static FileKind of(final String fileName) {
		final int dot = fileName.lastIndexOf('.');
		if (dot < 0 || dot == fileName.length() - 1) {
			return OTHER;
		}
		final String extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
		for (final FileKind kind : values()) {
			if (kind.extensions.contains(extension)) {
				return kind;
			}
		}
		return OTHER;
	}
}
