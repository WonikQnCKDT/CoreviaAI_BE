package org.wonik.global.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 첨부 암호화 저장(NFR-06). 저장 전에 AES-256-GCM으로 암호화하고, 파일 앞에 무작위 IV 12바이트를 붙인다.
 * GCM 인증 태그가 맞지 않으면(파일이 바뀌었거나 키가 다르면) 읽을 때 IOException이 난다.
 * 키는 설정값(app.file-storage.encryption-key, Base64 32바이트)으로만 받고 코드·로그에 남기지 않는다.
 * 키가 없거나 형식이 틀리면 시작 시점에 실패한다. 평문으로 저장하는 대체 경로는 두지 않는다.
 */
public final class EncryptedFileStorage implements FileStorage {

	private static final String TRANSFORMATION = "AES/GCM/NoPadding";
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;
	private static final int KEY_BYTES = 32;

	private final FileStorage delegate;
	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	public EncryptedFileStorage(final FileStorage delegate, final String base64Key) {
		this.delegate = delegate;
		this.key = parseKey(base64Key);
	}

	@Override
	public String save(final InputStream content) {
		final byte[] iv = new byte[IV_BYTES];
		random.nextBytes(iv);
		final InputStream encrypted = new SequenceInputStream(
			new ByteArrayInputStream(iv),
			new CipherInputStream(content, newCipher(Cipher.ENCRYPT_MODE, iv))
		);
		return delegate.save(encrypted);
	}

	@Override
	public InputStream open(final String storageKey) {
		final InputStream stored = delegate.open(storageKey);
		try {
			final byte[] iv = stored.readNBytes(IV_BYTES);
			if (iv.length != IV_BYTES) {
				stored.close();
				throw new CustomException(ErrorCode.FILE_STORAGE_ERROR);
			}
			return new CipherInputStream(stored, newCipher(Cipher.DECRYPT_MODE, iv));
		} catch (final IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
	}

	@Override
	public void delete(final String storageKey) {
		delegate.delete(storageKey);
	}

	private Cipher newCipher(final int mode, final byte[] iv) {
		try {
			final Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
			return cipher;
		} catch (final GeneralSecurityException e) {
			throw new IllegalStateException("암호화 초기화에 실패했습니다", e);
		}
	}

	static SecretKeySpec parseKey(final String base64Key) {
		if (base64Key == null || base64Key.isBlank()) {
			throw new IllegalStateException("app.file-storage.encryption-key 설정이 필요합니다");
		}
		final byte[] raw;
		try {
			raw = Base64.getDecoder().decode(base64Key.trim());
		} catch (final IllegalArgumentException e) {
			throw new IllegalStateException("app.file-storage.encryption-key는 Base64 형식이어야 합니다", e);
		}
		if (raw.length != KEY_BYTES) {
			throw new IllegalStateException("app.file-storage.encryption-key는 32바이트(AES-256)여야 합니다");
		}
		return new SecretKeySpec(raw, "AES");
	}
}
