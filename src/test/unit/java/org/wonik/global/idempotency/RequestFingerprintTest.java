package org.wonik.global.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequestFingerprintTest {

	@Test
	void sameFieldsProduceSameFingerprint() {
		assertThat(RequestFingerprint.of("title", 1L, null))
			.isEqualTo(RequestFingerprint.of("title", 1L, null));
	}

	@Test
	void differentValuesProduceDifferentFingerprint() {
		assertThat(RequestFingerprint.of("title", 1L))
			.isNotEqualTo(RequestFingerprint.of("title", 2L));
	}

	@Test
	void lengthPrefixSeparatesAdjacentFields() {
		assertThat(RequestFingerprint.of("ab", "c"))
			.isNotEqualTo(RequestFingerprint.of("a", "bc"));
	}

	@Test
	void nullIsDistinctFromTheTextNull() {
		assertThat(RequestFingerprint.of((Object) null))
			.isNotEqualTo(RequestFingerprint.of("null"));
	}

	@Test
	void fingerprintIsSha256HexDigest() {
		assertThat(RequestFingerprint.of("x")).matches("[0-9a-f]{64}");
	}
}
