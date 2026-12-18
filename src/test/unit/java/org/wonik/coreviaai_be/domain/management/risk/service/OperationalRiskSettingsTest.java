package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OperationalRiskSettingsTest {
	@Test
	@DisplayName("lifecycle defaults expose 90 inactive days and 30 grace days")
	void lifecycleDefaults() {
		final OperationalRiskSettings settings = OperationalRiskSettings.defaults();
		final OperationalRiskSettingsProvider provider = () -> settings;

		assertThat(provider.inactiveProjectDays()).isEqualTo(90);
		assertThat(provider.inactiveGraceDays()).isEqualTo(30);
		assertThat(provider.bottleneckWipThreshold()).isEqualTo(4);
		assertThat(provider.workloadSharePercent()).isEqualTo(40);
	}
}
