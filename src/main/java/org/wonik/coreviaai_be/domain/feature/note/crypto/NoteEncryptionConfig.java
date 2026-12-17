package org.wonik.coreviaai_be.domain.feature.note.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 노트 본문 암호화 키를 읽어 NoteContentConverter에 설치한다. 키가 없거나 형식이 틀리면 기동에 실패한다. */
@Configuration
public class NoteEncryptionConfig {

	@Bean
	NoteContentCipher noteContentCipher(@Value("${app.note-encryption.key}") final String base64Key) {
		final NoteContentCipher cipher = new NoteContentCipher(base64Key);
		NoteContentConverter.install(cipher);
		return cipher;
	}
}
