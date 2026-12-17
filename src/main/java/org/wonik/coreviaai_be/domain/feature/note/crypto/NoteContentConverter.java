package org.wonik.coreviaai_be.domain.feature.note.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 노트 본문 컬럼 변환기. 저장할 때 암호화하고 읽을 때 복호화한다. 제목은 목록·정렬에 쓰여 암호화하지 않는다.
 * JPA가 직접 만드는 객체라 키는 생성 시점에 주입받지 못한다. NoteEncryptionConfig가 기동할 때 한 번 설치한다.
 */
@Converter
public class NoteContentConverter implements AttributeConverter<String, String> {

	private static volatile NoteContentCipher cipher;

	static void install(final NoteContentCipher installed) {
		cipher = installed;
	}

	@Override
	public String convertToDatabaseColumn(final String attribute) {
		return attribute == null ? null : current().encrypt(attribute);
	}

	@Override
	public String convertToEntityAttribute(final String dbData) {
		return dbData == null ? null : current().decrypt(dbData);
	}

	private static NoteContentCipher current() {
		final NoteContentCipher current = cipher;
		if (current == null) {
			throw new IllegalStateException("노트 암호화 키가 아직 설치되지 않았습니다");
		}
		return current;
	}
}
