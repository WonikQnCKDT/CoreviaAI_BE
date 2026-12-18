package org.wonik.global.storage;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.function.ToLongFunction;

import org.springframework.data.domain.Sort;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.idempotency.RequestFingerprint;

/**
 * 파일 목록 조건(SCRUM-207, Confluence 08 '목록' 쿼리). 프로젝트 파일과 개인 파일이 같이 쓴다. 조건은 모두 AND다.
 * <ul>
 *   <li>q: 양끝 공백을 지운 뒤 0~100자. 표시 파일명 부분 일치(대소문자 무시). %·_·\는 글자 그대로 찾는다.</li>
 *   <li>sort: latest(기본, id 내림차순) | oldest(id 오름차순).</li>
 *   <li>type: {@link FileKind}의 쿼리 이름. favorite: true면 요청한 사람의 즐겨찾기만, false·생략은 조건 없음.</li>
 * </ul>
 * 커서는 범위(프로젝트·소유자)와 조건 지문을 함께 담아, 다른 조건의 커서를 400 INVALID_CURSOR로 거절한다.
 *
 * @param keyword  소문자로 바꾼 검색어. 빈 문자열이면 조건 없음
 * @param kind     파일 종류. null이면 조건 없음
 */
public record FileListQuery(String keyword, boolean oldestFirst, FileKind kind, boolean favoriteOnly) {

	public static final int KEYWORD_MAX_LENGTH = 100;
	private static final String CURSOR_PREFIX = "file1";
	private static final int CURSOR_MAX_LENGTH = 512;
	private static final int FINGERPRINT_LENGTH = 16;
	private static final char LIKE_ESCAPE = '\\';

	/** 쿼리 문자열을 검증해 조건으로 바꾼다. 형식이 틀리면 INVALID_FILE_LIST_QUERY. */
	public static FileListQuery of(final String q, final String sort, final String type, final String favorite) {
		final String keyword = q == null ? "" : q.strip();
		if (keyword.length() > KEYWORD_MAX_LENGTH) {
			throw new CustomException(ErrorCode.INVALID_FILE_LIST_QUERY);
		}
		return new FileListQuery(keyword.toLowerCase(Locale.ROOT), oldestFirst(sort), FileKind.fromQuery(type),
			favoriteOnly(favorite));
	}

	private static boolean oldestFirst(final String sort) {
		if (sort == null || sort.isEmpty() || "latest".equals(sort)) {
			return false;
		}
		if ("oldest".equals(sort)) {
			return true;
		}
		throw new CustomException(ErrorCode.INVALID_FILE_LIST_QUERY);
	}

	/** true·false만 받는다(1·yes 같은 다른 표기는 400). */
	private static boolean favoriteOnly(final String favorite) {
		if (favorite == null || favorite.isEmpty() || "false".equals(favorite)) {
			return false;
		}
		if ("true".equals(favorite)) {
			return true;
		}
		throw new CustomException(ErrorCode.INVALID_FILE_LIST_QUERY);
	}

	/** 검색어 LIKE 패턴(소문자, 이스케이프 문자는 {@link #likeEscape()}). 검색어가 없으면 null. */
	public String keywordPattern() {
		if (keyword.isEmpty()) {
			return null;
		}
		final String escaped = keyword
			.replace(String.valueOf(LIKE_ESCAPE), "" + LIKE_ESCAPE + LIKE_ESCAPE)
			.replace("%", LIKE_ESCAPE + "%")
			.replace("_", LIKE_ESCAPE + "_");
		return "%" + escaped + "%";
	}

	public static char likeEscape() {
		return LIKE_ESCAPE;
	}

	/** 정렬 키(id) 정렬. */
	public Sort sort() {
		return Sort.by(oldestFirst ? Sort.Direction.ASC : Sort.Direction.DESC, "id");
	}

	/** scope(예: project:3, owner:7)와 이 조건에 묶인 커서. */
	public String encodeCursor(final String scope, final long id) {
		final String payload = String.join("|", CURSOR_PREFIX, scope, fingerprint(), Long.toString(id));
		return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * @return 커서가 없으면 null(첫 페이지)
	 * @throws CustomException INVALID_CURSOR 형식이 틀리거나 범위·조건이 다른 커서일 때
	 */
	public Long decodeCursor(final String scope, final String cursor) {
		if (cursor == null || cursor.isEmpty()) {
			return null;
		}
		try {
			if (cursor.length() > CURSOR_MAX_LENGTH) {
				throw new IllegalArgumentException();
			}
			final String[] fields = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8)
				.split("\\|", -1);
			if (fields.length != 4 || !CURSOR_PREFIX.equals(fields[0]) || !scope.equals(fields[1])
				|| !fingerprint().equals(fields[2])) {
				throw new IllegalArgumentException();
			}
			final long id = Long.parseLong(fields[3]);
			if (id <= 0) {
				throw new IllegalArgumentException();
			}
			return id;
		} catch (final IllegalArgumentException invalid) {
			throw new CustomException(ErrorCode.INVALID_CURSOR);
		}
	}

	/**
	 * size + 1개까지 읽은 결과로 한 쪽을 만든다. 다음 커서는 이 조건과 scope에 묶인다.
	 *
	 * @param fetched 이 조건의 정렬 순서로 읽은 결과(size + 1개 이하)
	 */
	public <T> CursorPage<T> toPage(final String scope, final List<T> fetched, final int size, final ToLongFunction<T> idOf) {
		final boolean hasNext = fetched.size() > size;
		final List<T> items = hasNext ? List.copyOf(fetched.subList(0, size)) : List.copyOf(fetched);
		final String nextCursor = hasNext ? encodeCursor(scope, idOf.applyAsLong(items.get(items.size() - 1))) : null;
		return new CursorPage<>(items, nextCursor, hasNext);
	}

	private String fingerprint() {
		return RequestFingerprint.of(keyword, oldestFirst, kind, favoriteOnly).substring(0, FINGERPRINT_LENGTH);
	}
}
