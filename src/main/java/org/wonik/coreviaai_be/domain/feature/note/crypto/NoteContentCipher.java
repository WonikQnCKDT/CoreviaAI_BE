package org.wonik.coreviaai_be.domain.feature.note.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 노트 본문 암호화(AES-256-GCM, NFR-06). 저장 값은 무작위 IV 12바이트와 암호문·인증 태그를 이어 Base64로 적은 문자열이다.
 * 키는 설정값(app.note-encryption.key, Base64 32바이트)으로만 받고 코드·로그·예외 메시지에 남기지 않는다.
 * 인증 태그가 맞지 않으면(값이 바뀌었거나 키가 다르면) 평문으로 대체하지 않고 예외를 던진다.
 */
public final class NoteContentCipher {

	private static final String TRANSFORMATION = "AES/GCM/NoPadding";
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;
	private static final int KEY_BYTES = 32;

	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	public NoteContentCipher(final String base64Key) {
		this.key = parseKey(base64Key);
	}

	public String encrypt(final String plain) {
		final byte[] iv = new byte[IV_BYTES];
		random.nextBytes(iv);
		try {
			final Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			final byte[] body = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			final byte[] stored = new byte[IV_BYTES + body.length];
			System.arraycopy(iv, 0, stored, 0, IV_BYTES);
			System.arraycopy(body, 0, stored, IV_BYTES, body.length);
			return Base64.getEncoder().encodeToString(stored);
		} catch (final GeneralSecurityException e) {
			throw new IllegalStateException("노트 암호화에 실패했습니다", e);
		}
	}

	public String decrypt(final String stored) {
		final byte[] raw = decodeStored(stored);
		try {
			final Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES));
			return new String(cipher.doFinal(raw, IV_BYTES, raw.length - IV_BYTES), StandardCharsets.UTF_8);
		} catch (final GeneralSecurityException e) {
			throw new IllegalStateException("노트 복호화에 실패했습니다. 키 설정 또는 저장 값을 확인하세요", e);
		}
	}

	private static byte[] decodeStored(final String stored) {
		final byte[] raw;
		try {
			raw = Base64.getDecoder().decode(stored);
		} catch (final IllegalArgumentException e) {
			throw new IllegalStateException("노트 암호문 형식이 올바르지 않습니다", e);
		}
		if (raw.length < IV_BYTES + TAG_BITS / Byte.SIZE) {
			throw new IllegalStateException("노트 암호문 형식이 올바르지 않습니다");
		}
		return raw;
	}

	static SecretKeySpec parseKey(final String base64Key) {
		if (base64Key == null || base64Key.isBlank()) {
			throw new IllegalStateException("app.note-encryption.key 설정이 필요합니다");
		}
		final byte[] raw;
		try {
			raw = Base64.getDecoder().decode(base64Key.trim());
		} catch (final IllegalArgumentException e) {
			throw new IllegalStateException("app.note-encryption.key는 Base64 형식이어야 합니다", e);
		}
		if (raw.length != KEY_BYTES) {
			throw new IllegalStateException("app.note-encryption.key는 32바이트(AES-256)여야 합니다");
		}
		return new SecretKeySpec(raw, "AES");
	}
}
