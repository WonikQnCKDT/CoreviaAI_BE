package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProjectFileNormalizationTest {

	@Test
	void 표시용_파일명에서_경로와_제어문자를_걷어낸다() {
		assertThat(ProjectFileService.displayName("C:\\docs\\발주서.xlsx")).isEqualTo("발주서.xlsx");
		assertThat(ProjectFileService.displayName("../../etc/passwd")).isEqualTo("passwd");
		assertThat(ProjectFileService.displayName("a\r\nb.txt")).isEqualTo("ab.txt");
		assertThat(ProjectFileService.displayName(null)).isEqualTo("file");
		assertThat(ProjectFileService.displayName("   ")).isEqualTo("file");
		assertThat(ProjectFileService.displayName("가".repeat(300))).hasSize(255);
	}

	@Test
	void 잘못된_Content_Type은_기본값으로_바꾼다() {
		assertThat(ProjectFileService.contentType("text/plain; charset=utf-8")).isEqualTo("text/plain");
		assertThat(ProjectFileService.contentType("invalid")).isEqualTo("application/octet-stream");
		assertThat(ProjectFileService.contentType(null)).isEqualTo("application/octet-stream");
		assertThat(ProjectFileService.contentType("application/" + "x".repeat(100)))
			.isEqualTo("application/octet-stream");
	}
}
