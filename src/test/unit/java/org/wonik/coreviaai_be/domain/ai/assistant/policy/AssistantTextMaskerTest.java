package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AssistantTextMaskerTest {

	private final AssistantTextMasker masker = new AssistantTextMasker("");

	@Test
	@DisplayName("표에서 항목 옆의 값만 숨기고 일반 질문은 보존한다")
	void separatesTableValuesFromQuestions() {
		assertThat(masker.mask("| 고객사 | 가상 회사 | 검토 |")).isEqualTo("| 고객사 | ****| 검토 |");
		assertThat(masker.mask("내 담당 업무 알려줘")).isEqualTo("내 담당 업무 알려줘");
		assertThat(masker.mask("담당자: 업무 담당자명")).isEqualTo("담당자: ****");
		assertThat(masker.mask("customer_name=Test Co.")).isEqualTo("customer_name=****.");
	}

	@Test
	@DisplayName("한 줄에 연속된 이름, 고객사, 공정 표기 뒤의 값만 숨기고 다음 문장을 남긴다")
	void masksInlineFields() {
		assertThat(masker.mask("요약. 담당 모의담당 고객 가상 회사 공정 시범공정. 내일 회의"))
			.isEqualTo("요약. 담당 **** 고객 **** 공정 ****. 내일 회의");
	}

	@ParameterizedTest
	@ValueSource(strings = {"담당자: ", "성명=", "고객사명：", "**공정 정보**: ", "Client Name: ", "PROCESS="})
	@DisplayName("구분 기호와 대소문자가 달라도 여러 단어인 값을 숨긴다")
	void masksField(final String label) {
		assertThat(masker.mask(label + "가상 회사\n남길 문장")).isEqualTo(label + "****\n남길 문장");
	}

	@Test
	@DisplayName("공통 마스킹을 거쳐 연락처, 식별 번호, 인증 정보를 가린다")
	void reusesCommonRules() {
		assertThat(masker.mask("test@example.invalid 010-0000-0000 000101-3000000 token=fixture"))
			.isEqualTo("**** **** **** token=****");
	}

	@Test
	@DisplayName("용어는 정규식이 아닌 문자 그대로 비교하고 문서에서 얻은 이름은 다른 요청에 쓰지 않는다")
	void scopesKnownNames() {
		final AssistantTextMasker configured = new AssistantTextMasker(" A+B ,A+B(1), ,A+B");
		final AssistantTextMasker document = configured.withNames(Arrays.asList("모의이름", null));
		final String text = "a+b(1)과 모의이름의 보고. AAB";
		assertThat(document.mask(text)).isEqualTo("****과 ****의 보고. AAB");
		assertThat(configured.mask(text)).isEqualTo("****과 모의이름의 보고. AAB");
	}

	@Test
	@DisplayName("비어 있는 입력과 일반 업무 문장을 처리한다")
	void preservesNonSensitiveText() {
		assertThat(masker.mask(null)).isEmpty();
		assertThat(masker.mask("")).isEmpty();
		final String text = "고객센터에서 처리했다. 공정표를 갱신했다.\n담당자가 승인했다.";
		assertThat(masker.mask(text)).isEqualTo(text);
	}

	@Test
	@DisplayName("긴 한 줄도 값의 끝부분까지 가린다")
	void masksLongLine() {
		final String input = "공정명: " + "가".repeat(100_000) + "끝부분\n다음 줄";
		assertTimeout(Duration.ofSeconds(5), () ->
			assertThat(masker.mask(input)).isEqualTo("공정명: ****\n다음 줄"));
	}
}
