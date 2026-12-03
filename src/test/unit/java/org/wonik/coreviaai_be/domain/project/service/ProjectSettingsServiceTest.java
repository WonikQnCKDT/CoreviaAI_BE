package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFeatureAssignment;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.service.command.UpdateProjectSettingsCommand;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.EntityManager;

@ExtendWith(MockitoExtension.class)
class ProjectSettingsServiceTest {

	private static final long PROJECT_ID = 7L;
	private static final long VERSION = 3L;
	private static final AuditActor PM = new AuditActor(1L, null);

	@Mock
	private ProjectAccessPolicy accessPolicy;
	@Mock
	private ProjectActionGate projectActionGate;
	@Mock
	private ProjectFeatureAssignmentRepository featureRepository;
	@Mock
	private Project project;
	@Mock
	private EntityManager entityManager;
	@Mock
	private AuditLogger auditLogger;
	@InjectMocks
	private ProjectSettingsService service;

	@Test
	void resendingExistingFeaturesDoesNotProduceAnUpdate() {
		givenProjectFeatures(ProjectFeature.KANBAN);

		service.update(PM, PROJECT_ID, features(Set.of(ProjectFeature.KANBAN)));

		verifyNoInteractions(entityManager, auditLogger);
	}

	@Test
	void aDifferentFeatureSetIsRejectedBeforeWritingSettings() {
		givenProjectFeatures(ProjectFeature.KANBAN);

		assertThatThrownBy(() -> service.update(PM, PROJECT_ID, features(Set.of(ProjectFeature.WBS))))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.PROJECT_FEATURES_IMMUTABLE));
		verifyNoInteractions(entityManager, auditLogger);
	}

	private void givenProjectFeatures(final ProjectFeature feature) {
		when(accessPolicy.getManagedProjectForUpdate(PM.userId(), PROJECT_ID)).thenReturn(project);
		when(project.getVersion()).thenReturn(VERSION);
		when(featureRepository.findAllByProjectIdOrderById(PROJECT_ID))
			.thenReturn(List.of(ProjectFeatureAssignment.of(PROJECT_ID, feature)));
	}

	private static UpdateProjectSettingsCommand features(final Set<ProjectFeature> features) {
		return new UpdateProjectSettingsCommand(VERSION, null, null, null, features, null, false);
	}
}
