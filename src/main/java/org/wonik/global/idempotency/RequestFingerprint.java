package org.wonik.global.idempotency;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 같은 request_id가 다른 입력으로 재사용되었는지 가리는 요청 지문. 호출자가 필드를 정규형(정렬, 공백 제거,
 * 소수 자릿수 정리)으로 만들어 넘긴다. 각 필드는 길이를 앞에 붙여 구분하며, null은 별도 표식으로 구별한다.
 */
public final class RequestFingerprint {

	private static final int NULL_MARKER = -1;

	private RequestFingerprint() {
	}

	public static String of(final Object... fields) {
		try {
			final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			final DataOutputStream out = new DataOutputStream(bytes);
			for (final Object field : fields) {
				if (field == null) {
					out.writeInt(NULL_MARKER);
				} else {
					final byte[] value = field.toString().getBytes(StandardCharsets.UTF_8);
					out.writeInt(value.length);
					out.write(value);
				}
			}
			out.flush();
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
		} catch (final NoSuchAlgorithmException impossible) {
			throw new IllegalStateException("Java runtime must support SHA-256", impossible);
		} catch (final IOException impossible) {
			throw new UncheckedIOException(impossible);
		}
	}
}
