package org.wonik.coreviaai_be.domain.knowledge.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class KnowledgeMarkdownCleanerTest {

	private final KnowledgeMarkdownCleaner cleaner = new KnowledgeMarkdownCleaner();

	@Test
	@DisplayName("본문이 비어 있거나 공백뿐이면 빈 글자를 돌려준다")
	void blankBecomesEmpty() {
		assertThat(cleaner.clean(null)).isEmpty();
		assertThat(cleaner.clean("   ")).isEmpty();
	}

	@Test
	@DisplayName("Markdown 이미지와 base64 이미지를 뺀다")
	void removesInlineImages() {
		assertThat(cleaner.clean("설명 ![화면](https://example.com/a.png) 끝")).isEqualTo("설명  끝");
		assertThat(cleaner.clean("![로고](data:image/png;base64,AAAA)\n본문")).isEqualTo("본문");
	}

	@Test
	@DisplayName("참조형 이미지와 HTML 이미지(대소문자 무관)를 뺀다")
	void removesReferenceAndHtmlImages() {
		assertThat(cleaner.clean("![그림][ref1] 본문")).isEqualTo("본문");
		assertThat(cleaner.clean("앞<IMG src=\"x.png\" alt=\"a\">뒤")).isEqualTo("앞뒤");
	}

	@Test
	@DisplayName("일반 링크는 글의 일부라 그대로 둔다")
	void keepsLinks() {
		assertThat(cleaner.clean("[링크](https://example.com) 유지")).isEqualTo("[링크](https://example.com) 유지");
	}

	@Test
	@DisplayName("이미지를 뗀 자리에 남은 여러 빈 줄은 한 줄로 줄이고 윈도우 줄바꿈도 정리한다")
	void collapsesBlankLines() {
		assertThat(cleaner.clean("# 제목\r\n\r\n![a](b)\r\n\r\n\r\n본문")).isEqualTo("# 제목\n\n본문");
	}
}

