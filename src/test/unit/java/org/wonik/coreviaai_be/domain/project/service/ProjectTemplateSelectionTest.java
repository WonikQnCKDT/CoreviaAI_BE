package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.ProjectTemplateDefinition;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectTemplateRepository;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;

import tools.jackson.databind.json.JsonMapper;

class ProjectTemplateSelectionTest {
	private final ProjectTemplateRepository repository = mock(ProjectTemplateRepository.class);
	private final ProjectTemplateService service = new ProjectTemplateService(repository, mock(AuditLogger.class), new JsonMapper(),
		new ProjectActionPolicy());

	@Test
	void rejectsMissingAndInactiveTemplates() {
		when(repository.findByTemplateKey("MISSING")).thenReturn(Optional.empty());
		when(repository.findByTemplateKey("INACTIVE")).thenReturn(Optional.of(ProjectTemplateDefinition.create(
			"INACTIVE", "Inactive", Methodology.NONE, null, "{}", "INACTIVE")));

		assertThatThrownBy(() -> service.defaultPhases("MISSING")).isInstanceOf(CustomException.class);
		assertThatThrownBy(() -> service.defaultPhases("INACTIVE")).isInstanceOf(CustomException.class);
	}

	@Test
	void returnsActiveTemplatePhases() {
		when(repository.findByTemplateKey("ACTIVE")).thenReturn(Optional.of(ProjectTemplateDefinition.create(
			"ACTIVE", "Active", Methodology.NONE, null, "{\"phases\":[\"Plan\"]}", "ACTIVE")));

		assertThat(service.defaultPhases("ACTIVE")).containsExactly("Plan");
	}
}
