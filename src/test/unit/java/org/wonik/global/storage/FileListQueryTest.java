package org.wonik.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Sort;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;

class FileListQueryTest {

	private static final String SCOPE = "project:1";

	@Test
	@DisplayName("모두 비우면 조건 없음·최신순이다")
	void defaults() {
		final FileListQuery query = FileListQuery.of(null, null, null, null);
		assertThat(query).isEqualTo(new FileListQuery("", false, null, false));
		assertThat(query.keywordPattern()).isNull();
		assertThat(query.sort().getOrderFor("id").getDirection()).isEqualTo(Sort.Direction.DESC);
		assertThat(FileListQuery.of("", "", "", "")).isEqualTo(query);
	}

	@Test
	@DisplayName("검색어는 양끝 공백을 지우고 소문자로 바꾸며, 100자까지 받고 101자는 400이다")
	void keywordLength() {
		assertThat(FileListQuery.of("  Report  ", "oldest", "pdf", "true"))
			.isEqualTo(new FileListQuery("report", true, FileKind.PDF, true));
		assertThat(FileListQuery.of("   ", null, null, null).keyword()).isEmpty();
		assertThat(FileListQuery.of("가".repeat(100), null, null, null).keyword()).hasSize(100);
		assertThat(FileListQuery.of(" " + "가".repeat(100) + " ", null, null, null).keyword()).hasSize(100);
		expectInvalid(() -> FileListQuery.of("가".repeat(101), null, null, null));
	}

	@ParameterizedTest
	@CsvSource(value = {
		"NULL, LATEST, NULL, NULL",
		"NULL, newest, NULL, NULL",
		"NULL, NULL, NULL, 1",
		"NULL, NULL, NULL, yes",
		"NULL, NULL, NULL, TRUE",
		"NULL, NULL, word2, NULL"
	}, nullValues = "NULL")
	@DisplayName("정렬·즐겨찾기·종류의 모르는 값은 INVALID_FILE_LIST_QUERY다")
	void rejectsUnknownValues(final String q, final String sort, final String type, final String favorite) {
		expectInvalid(() -> FileListQuery.of(q, sort, type, favorite));
	}

	@Test
	@DisplayName("LIKE 패턴은 %·_·역슬래시를 글자 그대로 찾도록 이스케이프한다")
	void escapesLikePattern() {
		assertThat(FileListQuery.of("100%_a\\b", null, null, null).keywordPattern())
			.isEqualTo("%100\\%\\_a\\\\b%");
		assertThat(FileListQuery.likeEscape()).isEqualTo('\\');
	}

	@Test
	@DisplayName("오래된순이면 id 오름차순이다")
	void oldestSort() {
		assertThat(FileListQuery.of(null, "oldest", null, null).sort().getOrderFor("id").getDirection())
			.isEqualTo(Sort.Direction.ASC);
	}

	@Test
	@DisplayName("커서는 같은 범위·조건에서만 풀리고, 범위나 조건 하나만 달라도 INVALID_CURSOR다")
	void cursorIsBoundToScopeAndCondition() {
		final FileListQuery query = FileListQuery.of("보고", "oldest", "pdf", "true");
		final String cursor = query.encodeCursor(SCOPE, 42);
		assertThat(query.decodeCursor(SCOPE, cursor)).isEqualTo(42L);
		assertThat(FileListQuery.of(" 보고 ", "oldest", "pdf", "true").decodeCursor(SCOPE, cursor)).isEqualTo(42L);

		expectInvalidCursor(() -> query.decodeCursor("project:2", cursor));
		expectInvalidCursor(() -> FileListQuery.of("보고서", "oldest", "pdf", "true").decodeCursor(SCOPE, cursor));
		expectInvalidCursor(() -> FileListQuery.of("보고", null, "pdf", "true").decodeCursor(SCOPE, cursor));
		expectInvalidCursor(() -> FileListQuery.of("보고", "oldest", "word", "true").decodeCursor(SCOPE, cursor));
		expectInvalidCursor(() -> FileListQuery.of("보고", "oldest", "pdf", null).decodeCursor(SCOPE, cursor));
	}

	@Test
	@DisplayName("커서가 없으면 첫 쪽(null)이고, 형식이 틀리거나 id가 0 이하이거나 너무 길면 INVALID_CURSOR다")
	void rejectsMalformedCursor() {
		final FileListQuery query = FileListQuery.of(null, null, null, null);
		assertThat(query.decodeCursor(SCOPE, null)).isNull();
		assertThat(query.decodeCursor(SCOPE, "")).isNull();
		expectInvalidCursor(() -> query.decodeCursor(SCOPE, "not-a-cursor!"));
		expectInvalidCursor(() -> query.decodeCursor(SCOPE, encode("v1:5")));
		expectInvalidCursor(() -> query.decodeCursor(SCOPE, query.encodeCursor(SCOPE, 0)));
		expectInvalidCursor(() -> query.decodeCursor(SCOPE, query.encodeCursor(SCOPE, -1)));
		expectInvalidCursor(() -> query.decodeCursor(SCOPE, "a".repeat(513)));
	}

	@Test
	@DisplayName("size + 1개를 읽으면 다음 쪽이 있고 마지막 항목 id로 커서를 만든다. size개 이하면 다음 쪽이 없다")
	void toPage() {
		final FileListQuery query = FileListQuery.of(null, null, null, null);
		final CursorPage<Long> full = query.toPage(SCOPE, List.of(5L, 4L, 3L), 2, Long::longValue);
		assertThat(full.items()).containsExactly(5L, 4L);
		assertThat(full.hasNext()).isTrue();
		assertThat(query.decodeCursor(SCOPE, full.nextCursor())).isEqualTo(4L);

		final CursorPage<Long> exact = query.toPage(SCOPE, List.of(5L, 4L), 2, Long::longValue);
		assertThat(exact.hasNext()).isFalse();
		assertThat(exact.nextCursor()).isNull();
		assertThat(query.toPage(SCOPE, List.<Long>of(), 2, Long::longValue).items()).isEmpty();
	}

	private static String encode(final String payload) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
	}

	private static void expectInvalid(final Runnable action) {
		assertThatThrownBy(action::run).isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.INVALID_FILE_LIST_QUERY);
	}

	private static void expectInvalidCursor(final Runnable action) {
		assertThatThrownBy(action::run).isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.INVALID_CURSOR);
	}
}
