package org.wonik.coreviaai_be.domain.system.i18n.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.support.ApiIntegrationTestSupport;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectCreationLabelsApiIntegrationTest extends ApiIntegrationTestSupport {

	@Test
	void creationAndPermissionLabelsAreAvailableWithKoreanFallback() throws Exception {
		final List<String> keys = List.of("project.create.approver", "project.create.approverRequired",
			"project.create.stepPermissions", "project.create.actorAuto", "project.demoCreate.next",
			"project.actionPermission.tableLabel", "project.permissionScope.all");
		final var korean = readResponse(getAs(null, "/api/i18n/labels?lang=ko")).get("labels");
		for (final String language : List.of("en", "zh-TW")) {
			final var translated = readResponse(getAs(null, "/api/i18n/labels?lang=" + language)).get("labels");
			for (final String key : keys) {
				assertThat(korean.get(key).asString()).isNotBlank();
				assertThat(translated.get(key).asString()).isEqualTo(korean.get(key).asString());
			}
		}
	}
}
