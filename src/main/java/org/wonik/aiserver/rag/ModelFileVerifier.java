package org.wonik.aiserver.rag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 모델 파일이 적어 둔 SHA-256 지문과 같은지 확인한다(FR-KB-03, 조작된 모델 방지).
 * 지문이 적혀 있지 않거나, 파일이 없거나, 지문이 다르면 불러오지 않는다.
 * 큰 파일(수 GB)도 한 번에 메모리에 올리지 않고 조금씩 읽어 계산한다.
 */
final class ModelFileVerifier {

	private static final int BUFFER_SIZE = 1 << 20;

	private ModelFileVerifier() {
	}

	/**
	 * 반드시 있어야 하는 파일을 확인한다.
	 *
	 * @throws IllegalStateException 지문이 비었거나, 파일이 없거나, 지문이 다를 때. 메시지에는 파일 이름만 담는다
	 */
	static void verifyRequired(final Path file, final String expectedSha256) {
		if (expectedSha256 == null || expectedSha256.isBlank()) {
			throw new IllegalStateException("지문이 설정되지 않았습니다: " + file.getFileName());
		}
		if (!Files.isRegularFile(file)) {
			throw new IllegalStateException("모델 파일이 없습니다: " + file.getFileName());
		}
		final String actual = sha256(file);
		if (!actual.equals(expectedSha256.strip().toLowerCase(Locale.ROOT))) {
			throw new IllegalStateException("모델 파일 지문이 다릅니다: " + file.getFileName());
		}
	}

	/**
	 * 없을 수도 있는 파일(model.onnx_data)을 확인한다. 파일이 있으면 지문이 반드시 맞아야 하고,
	 * 파일이 없는데 지문만 적혀 있으면 잘못된 설정으로 본다.
	 */
	static void verifyOptional(final Path file, final String expectedSha256) {
		final boolean hasExpected = expectedSha256 != null && !expectedSha256.isBlank();
		if (!Files.exists(file)) {
			if (hasExpected) {
				throw new IllegalStateException("모델 파일이 없습니다: " + file.getFileName());
			}
			return;
		}
		verifyRequired(file, expectedSha256);
	}

	static String sha256(final Path file) {
		final MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
		}
		try (InputStream in = Files.newInputStream(file)) {
			final byte[] buffer = new byte[BUFFER_SIZE];
			int read;
			while ((read = in.read(buffer)) != -1) {
				digest.update(buffer, 0, read);
			}
		} catch (IOException e) {
			throw new IllegalStateException("모델 파일을 읽지 못했습니다: " + file.getFileName(), e);
		}
		return HexFormat.of().formatHex(digest.digest());
	}
}
