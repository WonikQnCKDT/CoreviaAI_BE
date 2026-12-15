package org.wonik.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class FileNameRulesTest {

	@Test
	@DisplayName("표시 파일명은 경로 앞부분·제어 문자를 지우고, 비면 file, 255자에서 자른다")
	void displayName() {
		assertThat(FileNameRules.displayName("../../etc/passwd")).isEqualTo("passwd");
		assertThat(FileNameRules.displayName("C:\\docs\\보고서.pdf")).isEqualTo("보고서.pdf");
		assertThat(FileNameRules.displayName("a\u0000b\r\n.txt")).isEqualTo("ab.txt");
		assertThat(FileNameRules.displayName("dir/")).isEqualTo("file");
		assertThat(FileNameRules.displayName(null)).isEqualTo("file");
		assertThat(FileNameRules.displayName("가".repeat(255))).hasSize(255);
		assertThat(FileNameRules.displayName("가".repeat(256))).hasSize(255);
	}

	@Test
	@DisplayName("Content-Type은 파라미터를 빼고, 형식 오류·100자 초과는 application/octet-stream이다")
	void contentType() {
		assertThat(FileNameRules.contentType("TEXT/HTML; charset=utf-8")).isEqualTo("text/html");
		assertThat(FileNameRules.contentType("  ")).isEqualTo("application/octet-stream");
		assertThat(FileNameRules.contentType("no-slash")).isEqualTo("application/octet-stream");
		assertThat(FileNameRules.contentType("a/" + "b".repeat(98))).hasSize(100);
		assertThat(FileNameRules.contentType("a/" + "b".repeat(99))).isEqualTo("application/octet-stream");
	}

	@Test
	@DisplayName("폴더 이름은 앞뒤 공백을 지우고 1~100자를 허용한다")
	void folderNameAccepted() {
		assertThat(FileNameRules.folderName("  설계  ")).isEqualTo("설계");
		assertThat(FileNameRules.folderName("a")).isEqualTo("a");
		assertThat(FileNameRules.folderName("a".repeat(100))).hasSize(100);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"   ", "a/b", "a\\b", "/"})
	@DisplayName("빈 이름·경로 구분자는 INVALID_FILE_FOLDER다")
	void folderNameRejected(final String name) {
		assertInvalidFolder(name);
	}

	@Test
	@DisplayName("101자 폴더 이름은 INVALID_FILE_FOLDER다")
	void folderNameTooLong() {
		assertInvalidFolder("a".repeat(101));
	}

	private static void assertInvalidFolder(final String name) {
		assertThatThrownBy(() -> FileNameRules.folderName(name))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_FILE_FOLDER));
	}
}
