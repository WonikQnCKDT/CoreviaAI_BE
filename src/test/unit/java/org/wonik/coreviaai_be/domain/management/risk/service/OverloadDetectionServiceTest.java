package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskReasonCode;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.service.result.DetectedRisk;

class OverloadDetectionServiceTest {

	private static final long PROJECT_ID = 7L;

	@Test
	void W03이_양수인_담당자만_과부하로_저장하고_부하율을_수치로_남긴다() {
		final RiskResult result = result(
			person(1L, "8.3333", "5", "3.3333", "166.67", OverloadJudge.Judgment.OVERLOAD_RISK),
			person(2L, "2", "5", "-3", "40", OverloadJudge.Judgment.NORMAL));

		final List<DetectedRisk> detected = OverloadDetectionService.overloaded(PROJECT_ID, result);

		assertThat(detected).hasSize(1);
		final DetectedRisk risk = detected.get(0);
		assertThat(risk.projectId()).isEqualTo(PROJECT_ID);
		assertThat(risk.reasonCode()).isEqualTo(RiskReasonCode.OVER_ALLOCATION);
		assertThat(risk.targetType()).isEqualTo(RiskTargetType.USER);
		assertThat(risk.targetId()).isEqualTo(1L);
		assertThat(risk.metricValue()).isEqualByComparingTo("166.67");
		assertThat(risk.detailsJson()).contains("\"w03\":3.3333", "\"rule\":\"W03>0\"");
	}

	@Test
	void W03이_0이면_과부하가_아니다() {
		final RiskResult result = result(
			person(3L, "5", "5", "0", "100", OverloadJudge.Judgment.NORMAL));

		assertThat(OverloadDetectionService.overloaded(PROJECT_ID, result)).isEmpty();
	}

	private static PersonLoadResult person(final long id, final String w01, final String w02, final String w03,
		final String w04, final OverloadJudge.Judgment judgment) {
		return new PersonLoadResult(id, new BigDecimal(w01), new BigDecimal(w02), new BigDecimal(w03),
			new BigDecimal(w04), judgment);
	}

	private static RiskResult result(final PersonLoadResult... persons) {
		return new RiskResult(PROJECT_ID, LocalDate.of(2026, 11, 24), LocalDate.of(2026, 12, 31),
			LocalDate.of(2026, 12, 31), 0, List.of(), List.of(persons));
	}
}
