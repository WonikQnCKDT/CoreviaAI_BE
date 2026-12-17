package org.wonik.coreviaai_be.domain.feature.wbs.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;

class WbsDraftInputFingerprintTest {

	@Test
	@DisplayName("같은 입력이면 같은 지문이고, 지문은 SHA-256 16진수 64자다")
	void sameInputGivesSameFingerprint() {
		final String first = WbsDraftInputFingerprint.of(command("목적", "요구", List.of("12월 오픈"), "지시"));
		final String second = WbsDraftInputFingerprint.of(command("목적", "요구", List.of("12월 오픈"), "지시"));

		assertThat(first).isEqualTo(second).hasSize(64).matches("[0-9a-f]{64}");
	}

	@Test
	@DisplayName("값의 경계가 모호해도 구분한다: (ab, c)와 (a, bc)는 다른 지문이다")
	void valueBoundaryIsNotAmbiguous() {
		assertThat(WbsDraftInputFingerprint.of(command("ab", "c", List.of(), null)))
			.isNotEqualTo(WbsDraftInputFingerprint.of(command("a", "bc", List.of(), null)));
	}

	@Test
	@DisplayName("null과 빈 문자열은 다른 입력이다")
	void nullAndEmptyDiffer() {
		assertThat(WbsDraftInputFingerprint.of(command(null, "요구", List.of(), null)))
			.isNotEqualTo(WbsDraftInputFingerprint.of(command("", "요구", List.of(), null)));
	}

	@Test
	@DisplayName("제약조건이 null이면 빈 목록과 같은 입력이다")
	void nullConstraintsEqualEmptyList() {
		assertThat(WbsDraftInputFingerprint.of(command("목적", null, null, null)))
			.isEqualTo(WbsDraftInputFingerprint.of(command("목적", null, List.of(), null)));
	}

	@Test
	@DisplayName("제약조건 순서가 바뀌면 다른 입력이다")
	void constraintOrderMatters() {
		assertThat(WbsDraftInputFingerprint.of(command("목적", null, List.of("A", "B"), null)))
			.isNotEqualTo(WbsDraftInputFingerprint.of(command("목적", null, List.of("B", "A"), null)));
	}

	@Test
	@DisplayName("제약조건 목록과 다음 값의 경계를 구분한다: [a] + 지시 b 와 [a, b] + 지시 없음은 다르다")
	void listBoundaryIsNotAmbiguous() {
		assertThat(WbsDraftInputFingerprint.of(command(null, null, List.of("a"), "b")))
			.isNotEqualTo(WbsDraftInputFingerprint.of(command(null, null, List.of("a", "b"), null)));
	}

	private static GenerateWbsDraftCommand command(
		final String purpose,
		final String requirements,
		final List<String> constraints,
		final String instruction
	) {
		return new GenerateWbsDraftCommand(purpose, requirements, constraints, instruction);
	}
}
