package org.wonik.coreviaai_be.domain.feature.note.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class NoteContentConverterTest {

	private static final String KEY = Base64.getEncoder()
		.encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII));

	@Test
	void 변환기를_거치면_저장_값은_암호문이고_읽으면_원문이_된다() {
		NoteContentConverter.install(new NoteContentCipher(KEY));
		final NoteContentConverter converter = new NoteContentConverter();

		final String stored = converter.convertToDatabaseColumn("업무 일지 본문");

		assertThat(stored).isNotEqualTo("업무 일지 본문");
		assertThat(converter.convertToEntityAttribute(stored)).isEqualTo("업무 일지 본문");
	}

	@Test
	void null은_암호화하지_않고_null로_유지한다() {
		NoteContentConverter.install(new NoteContentCipher(KEY));
		final NoteContentConverter converter = new NoteContentConverter();

		assertThat(converter.convertToDatabaseColumn(null)).isNull();
		assertThat(converter.convertToEntityAttribute(null)).isNull();
	}
}
