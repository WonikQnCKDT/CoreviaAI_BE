package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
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
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectSettingHistoryRepository;
import org.wonik.coreviaai_be.domain.project.service.command.UpdateProjectSettingsCommand;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.json.JsonMapper;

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
	private ProjectPhaseRepository phaseRepository;
	@Mock
	private ProjectSettingHistoryRepository historyRepository;
	@Mock
	private JsonMapper jsonMapper;
	@Mock
	private Clock clock;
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
	void unavailableFeatureIsRejectedBeforeWritingSettings() {
		givenProjectFeatures(ProjectFeature.KANBAN);

		assertThatThrownBy(() -> service.update(PM, PROJECT_ID, features(Set.of(ProjectFeature.GIT))))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FEATURE_NOT_AVAILABLE));
		verifyNoInteractions(entityManager, auditLogger);
	}

	@Test
	void deliverablesRequireAProjectPhase() {
		givenProjectFeatures(ProjectFeature.KANBAN);
		assertThatThrownBy(() -> service.update(PM, PROJECT_ID, features(Set.of(ProjectFeature.DELIVERABLE))))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FEATURE_NOT_AVAILABLE));
		verifyNoInteractions(entityManager, auditLogger);
	}

	@Test
	void enablingGateWithoutAnApproverIsRejected() {
		givenProjectFeatures(ProjectFeature.KANBAN);
		when(phaseRepository.countByProjectId(PROJECT_ID)).thenReturn(1L);
		when(phaseRepository.findAllByProjectIdOrderByPhaseOrder(PROJECT_ID)).thenReturn(List.of(
			org.wonik.coreviaai_be.domain.project.entity.ProjectPhase.of(PROJECT_ID, "준비", 1, null)));
		when(clock.instant()).thenReturn(Instant.parse("2026-12-03T00:00:00Z"));
		assertThatThrownBy(() -> service.update(PM, PROJECT_ID,
			features(Set.of(ProjectFeature.KANBAN, ProjectFeature.DELIVERABLE))))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.GATE_APPROVER_REQUIRED));
	}

	@Test
	void addingAFeatureRecordsTheChange() {
		givenProjectFeatures(ProjectFeature.KANBAN);
		when(clock.instant()).thenReturn(Instant.parse("2026-12-03T00:00:00Z"));
		service.update(PM, PROJECT_ID, features(Set.of(ProjectFeature.KANBAN, ProjectFeature.WBS)));
		verify(featureRepository).save(org.mockito.ArgumentMatchers.argThat(row -> row.getFeature() == ProjectFeature.WBS));
		verify(historyRepository).save(org.mockito.ArgumentMatchers.any());
	}

	private void givenProjectFeatures(final ProjectFeature feature) {
		when(accessPolicy.getManagedProjectForUpdate(PM.userId(), PROJECT_ID)).thenReturn(project);
		when(project.getVersion()).thenReturn(VERSION);
		when(project.getId()).thenReturn(PROJECT_ID);
		when(featureRepository.findAllByProjectIdOrderById(PROJECT_ID))
			.thenReturn(List.of(ProjectFeatureAssignment.of(PROJECT_ID, feature)));
	}

	private static UpdateProjectSettingsCommand features(final Set<ProjectFeature> features) {
		return new UpdateProjectSettingsCommand(VERSION, null, null, null, features, null, false);
	}
}
