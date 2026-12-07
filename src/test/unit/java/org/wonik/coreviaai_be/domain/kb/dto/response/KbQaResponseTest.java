package org.wonik.coreviaai_be.domain.kb.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.kb.service.result.KbEvidence;
import org.wonik.coreviaai_be.domain.kb.service.result.KbQaResult;

class KbQaResponseTest {

	@Test
	void mapsAnsweredResultWithSourceLinkInfoOnly() {
		final KbQaResult result = KbQaResult.answered("정기 배포는 목요일입니다.",
			List.of(new KbEvidence(12L, 3, "릴리스 규칙", "본문", 2)));

		final KbQaResponse response = KbQaResponse.from(result);

		assertThat(response.found()).isTrue();
		assertThat(response.answer()).isEqualTo("정기 배포는 목요일입니다.");
		assertThat(response.aiGenerated()).isTrue();
		assertThat(response.sources()).singleElement().satisfies(source -> {
			assertThat(source.registrationId()).isEqualTo(12L);
			assertThat(source.versionNo()).isEqualTo(3);
			assertThat(source.title()).isEqualTo("릴리스 규칙");
		});
	}

	@Test
	void mapsNoEvidenceResultToNoDocumentMessage() {
		final KbQaResponse response = KbQaResponse.from(KbQaResult.noEvidence());

		assertThat(response.found()).isFalse();
		assertThat(response.answer()).isEqualTo("관련 문서 없음");
		assertThat(response.aiGenerated()).isFalse();
		assertThat(response.sources()).isEmpty();
	}
}
