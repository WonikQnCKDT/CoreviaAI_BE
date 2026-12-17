package org.wonik.coreviaai_be.domain.feature.note.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NoteTemplateRendererTest {

	@Test
	@DisplayName("알려진 자리표시자는 값으로 바뀌고 알 수 없는 자리표시자는 그대로 남는다")
	void replacesKnownPlaceholdersOnly() {
		final String rendered = NoteTemplateRenderer.render("날짜 {{date}}, 제목 {{title}}, 기타 {{unknown}}",
			Map.of("date", "2026-12-05", "title", "주간 회의"));

		assertThat(rendered).isEqualTo("날짜 2026-12-05, 제목 주간 회의, 기타 {{unknown}}");
	}

	@Test
	@DisplayName("값에 달러 기호나 역슬래시가 있어도 그대로 들어간다")
	void valueIsInsertedLiterally() {
		final String rendered = NoteTemplateRenderer.render("{{title}}", Map.of("title", "$1 \\ 끝"));

		assertThat(rendered).isEqualTo("$1 \\ 끝");
	}

	@Test
	@DisplayName("본문이 없으면 빈 문자열을 돌려준다")
	void nullOrEmptyContentRendersEmpty() {
		assertThat(NoteTemplateRenderer.render(null, Map.of())).isEmpty();
		assertThat(NoteTemplateRenderer.render("", Map.of())).isEmpty();
	}
}
