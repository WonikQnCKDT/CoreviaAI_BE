package org.wonik.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class FileKindTest {

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource({
		"보고서.pdf, PDF",
		"보고서.final.PDF, PDF",
		"a.xls, EXCEL", "a.XLSX, EXCEL", "a.csv, EXCEL",
		"a.doc, WORD", "a.docx, WORD",
		"a.ppt, PPT", "a.pptx, PPT",
		"a.hwp, HWP", "a.hwpx, HWP",
		"a.png, IMAGE", "a.jpg, IMAGE", "a.jpeg, IMAGE", "a.gif, IMAGE", "a.bmp, IMAGE", "a.webp, IMAGE", "a.svg, IMAGE",
		"a.zip, ARCHIVE", "a.7z, ARCHIVE", "a.rar, ARCHIVE", "a.tar, ARCHIVE", "a.tar.gz, ARCHIVE",
		".pdf, PDF",
		"pdf, OTHER",
		"a.pdf., OTHER",
		"a.txt, OTHER",
		"a.pdfx, OTHER",
		"README, OTHER"
	})
	@DisplayName("마지막 확장자로 대소문자 없이 판정하고, 점이 없거나 점으로 끝나면 OTHER다")
	void kindOfFileName(final String name, final FileKind expected) {
		assertThat(FileKind.of(name)).isEqualTo(expected);
	}

	@Test
	@DisplayName("쿼리 값은 소문자 종류 이름이고, 없거나 빈 값은 조건 없음(null)이다")
	void fromQuery() {
		assertThat(FileKind.fromQuery("pdf")).isEqualTo(FileKind.PDF);
		assertThat(FileKind.fromQuery("other")).isEqualTo(FileKind.OTHER);
		assertThat(FileKind.fromQuery(null)).isNull();
		assertThat(FileKind.fromQuery("")).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"PDF", "Pdf", "txt", " pdf", "images"})
	@DisplayName("모르는 종류 값·대문자는 INVALID_FILE_LIST_QUERY다")
	void rejectsUnknownQuery(final String raw) {
		assertThatThrownBy(() -> FileKind.fromQuery(raw))
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.INVALID_FILE_LIST_QUERY);
	}

	@Test
	@DisplayName("OTHER 판정에 쓰는 확장자 전체에는 OTHER가 없고 종류마다 겹치지 않는다")
	void knownExtensionsAreDistinct() {
		assertThat(FileKind.OTHER.extensions()).isEmpty();
		assertThat(FileKind.knownExtensions()).doesNotHaveDuplicates().contains("pdf", "gz", "hwpx");
	}
}
