package org.wonik.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class EncryptedFileStorageTest {

	private static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII));
	private static final String OTHER_KEY = Base64.getEncoder().encodeToString("Z".repeat(32).getBytes(StandardCharsets.US_ASCII));
	private static final byte[] PLAIN = "발주 내역 PLAINTEXT-MARKER 원문 내용".getBytes(StandardCharsets.UTF_8);
	private static final int IV_BYTES = 12;
	private static final int TAG_BYTES = 16;

	@TempDir
	Path root;

	private EncryptedFileStorage storage(final String key) {
		return new EncryptedFileStorage(new LocalFileStorage(root), key);
	}

	@Test
	void 저장한_내용은_같은_키로_읽으면_원본과_같다() throws IOException {
		final EncryptedFileStorage storage = storage(KEY);
		final String key = storage.save(new ByteArrayInputStream(PLAIN));
		try (InputStream in = storage.open(key)) {
			assertThat(in.readAllBytes()).isEqualTo(PLAIN);
		}
	}

	@Test
	void 디스크에는_평문이_없고_같은_내용도_매번_다른_암호문이_된다() throws IOException {
		final EncryptedFileStorage storage = storage(KEY);
		final String first = storage.save(new ByteArrayInputStream(PLAIN));
		final String second = storage.save(new ByteArrayInputStream(PLAIN));

		final byte[] firstBytes = Files.readAllBytes(root.resolve(first));
		assertThat(new String(firstBytes, StandardCharsets.ISO_8859_1)).doesNotContain("PLAINTEXT-MARKER");
		assertThat(firstBytes).hasSize(IV_BYTES + PLAIN.length + TAG_BYTES);
		assertThat(Files.readAllBytes(root.resolve(second))).isNotEqualTo(firstBytes);
	}

	@Test
	void 암호문이_바뀌면_읽을_때_실패한다() throws IOException {
		final EncryptedFileStorage storage = storage(KEY);
		final String key = storage.save(new ByteArrayInputStream(PLAIN));
		final Path file = root.resolve(key);
		final byte[] tampered = Files.readAllBytes(file);
		tampered[IV_BYTES] ^= 0x01;
		Files.write(file, tampered);

		assertThatThrownBy(() -> {
			try (InputStream in = storage.open(key)) {
				in.readAllBytes();
			}
		}).isInstanceOf(IOException.class);
	}

	@Test
	void 다른_키로_읽으면_실패한다() throws IOException {
		final String key = storage(KEY).save(new ByteArrayInputStream(PLAIN));

		assertThatThrownBy(() -> {
			try (InputStream in = storage(OTHER_KEY).open(key)) {
				in.readAllBytes();
			}
		}).isInstanceOf(IOException.class);
	}

	@Test
	void 없는_키는_FILE_NOT_FOUND이다() {
		assertThatThrownBy(() -> storage(KEY).open(UUID.randomUUID().toString()))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.FILE_NOT_FOUND);
	}

	@Test
	void 키가_없거나_형식이_틀리면_시작에_실패한다() {
		assertThatThrownBy(() -> EncryptedFileStorage.parseKey(null)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> EncryptedFileStorage.parseKey("   ")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> EncryptedFileStorage.parseKey("not base64 !!")).isInstanceOf(IllegalStateException.class);
		final String sixteenBytes = Base64.getEncoder().encodeToString(new byte[16]);
		assertThatThrownBy(() -> EncryptedFileStorage.parseKey(sixteenBytes)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 빈_내용도_암호화하고_되돌린다() throws IOException {
		final EncryptedFileStorage storage = storage(KEY);
		final String key = storage.save(new ByteArrayInputStream(new byte[0]));
		assertThat(Files.size(root.resolve(key))).isEqualTo(IV_BYTES + TAG_BYTES);
		try (InputStream in = storage.open(key)) {
			assertThat(in.readAllBytes()).isEmpty();
		}
	}
}
