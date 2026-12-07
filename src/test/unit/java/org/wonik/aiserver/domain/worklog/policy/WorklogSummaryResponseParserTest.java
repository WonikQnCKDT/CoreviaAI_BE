package org.wonik.aiserver.domain.worklog.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

class WorklogSummaryResponseParserTest {

	private final WorklogSummaryResponseParser parser = new WorklogSummaryResponseParser(JsonMapper.builder().build());

	@Test
	void parsesSummaryTextAndWarnings() {
		final var result = parser.parse("""
			{"completed":[],"inProgress":[{"text":"Test result 9/10","sourceWorklogIds":[17]}],
			 "issues":[],"warnings":["Release approval remains pending"]}
			""");
		assertThat(result.inProgress().get(0).text()).isEqualTo("Test result 9/10");
		assertThat(result.warnings()).containsExactly("Release approval remains pending");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"not JSON",
		"{\"completed\":[],\"inProgress\":[],\"issues\":[]}",
		"{\"completed\":[],\"inProgress\":[],\"issues\":[],\"warnings\":[]} {}",
		"{\"completed\":[],\"completed\":[],\"inProgress\":[],\"issues\":[],\"warnings\":[]}",
		"{\"completed\":[{\"text\":\"a\",\"sourceWorklogIds\":[\"17\"]}],\"inProgress\":[],\"issues\":[],\"warnings\":[]}"
	})
	void rejectsMalformedOrAmbiguousResponse(final String answer) {
		assertThatThrownBy(() -> parser.parse(answer)).isInstanceOfSatisfying(CustomException.class,
			ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
	}

}
