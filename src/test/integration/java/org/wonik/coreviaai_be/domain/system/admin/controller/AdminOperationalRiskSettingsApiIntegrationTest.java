package org.wonik.coreviaai_be.domain.system.admin.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminOperationalRiskSettingsApiIntegrationTest extends AdminApiTestSupport {
	private static final String URL = "/api/admin/operational-risk-settings";

	@Test
	@DisplayName("관리자가 운영 기준을 바꾸면 이후 조회와 변경 이력에 반영된다")
	void updateAndReadHistory() throws Exception {
		getAs(adminCookie, URL)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.inactiveProjectDays").value(90))
			.andExpect(jsonPath("$.response.inactiveGraceDays").value(30));

		putJson(adminCookie, body("bottleneckWipThreshold", 5, "workloadSharePercent", 45,
			"inactiveProjectDays", 120, "inactiveGraceDays", 20, "reason", "운영 기준 조정"), URL)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.bottleneckWipThreshold").value(5))
			.andExpect(jsonPath("$.response.workloadSharePercent").value(45));

		getAs(adminCookie, URL + "/histories")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response[0].inactiveProjectDays").value(120))
			.andExpect(jsonPath("$.response[0].inactiveGraceDays").value(20))
			.andExpect(jsonPath("$.response[0].reason").value("운영 기준 조정"));
	}

	@Test
	@DisplayName("유예 기간이 비활동 기준보다 길면 설정을 거부한다")
	void rejectsInvalidGracePeriod() throws Exception {
		putJson(adminCookie, body("bottleneckWipThreshold", 4, "workloadSharePercent", 40,
			"inactiveProjectDays", 30, "inactiveGraceDays", 31, "reason", "invalid"), URL)
			.andExpect(status().isBadRequest());
	}
}
