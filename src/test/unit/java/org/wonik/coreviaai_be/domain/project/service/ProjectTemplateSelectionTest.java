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
		when(repository.findById(999L)).thenReturn(Optional.empty());
		when(repository.findById(2L)).thenReturn(Optional.of(ProjectTemplateDefinition.create(
			"Inactive", Methodology.NONE, null, "{}", "INACTIVE")));

		assertThatThrownBy(() -> service.defaultPhases(999L)).isInstanceOf(CustomException.class);
		assertThatThrownBy(() -> service.defaultPhases(2L)).isInstanceOf(CustomException.class);
	}

	@Test
	void returnsActiveTemplatePhases() {
		when(repository.findById(3L)).thenReturn(Optional.of(ProjectTemplateDefinition.create(
			"Active", Methodology.NONE, null, "{\"phases\":[\"Plan\"]}", "ACTIVE")));

		assertThat(service.defaultPhases(3L)).containsExactly("Plan");
	}
}
