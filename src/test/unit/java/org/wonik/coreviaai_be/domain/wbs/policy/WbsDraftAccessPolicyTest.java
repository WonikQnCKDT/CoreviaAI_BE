package org.wonik.coreviaai_be.domain.wbs.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@ExtendWith(MockitoExtension.class)
class WbsDraftAccessPolicyTest {

	private static final long PM = 10L;
	private static final long PROJECT = 1L;

	@Mock
	private ProjectAccessPolicy accessPolicy;
	@Mock
	private ProjectActionGate projectActionGate;
	@Mock
	private ProjectFeatureAssignmentRepository featureRepository;
	@Mock
	private ProjectPhaseRepository phaseRepository;
	@InjectMocks
	private WbsDraftAccessPolicy policy;

	@Test
	@DisplayName("PM이고 WBS_EDIT 행위 권한이 있으며 단계와 WBS 기능이 있으면 프로젝트를 돌려준다")
	void allowsPmWhenGateAndRulesPass() {
		final Project project = mock(Project.class);
		when(accessPolicy.getManagedProject(PM, PROJECT)).thenReturn(project);
		when(phaseRepository.countByProjectId(PROJECT)).thenReturn(3L);
		when(featureRepository.existsByProjectIdAndFeature(PROJECT, ProjectFeature.WBS)).thenReturn(true);

		assertThat(policy.getDraftableProject(PM, PROJECT)).isSameAs(project);
		verify(projectActionGate).require(PM, PROJECT, ProjectAction.WBS_EDIT);
	}

	@Test
	@DisplayName("PM 확인 뒤에 행위 권한을 판정한다. 비 PM은 판정 전에 403으로 끝난다")
	void checksPmBeforeGate() {
		when(accessPolicy.getManagedProject(anyLong(), anyLong()))
			.thenThrow(new CustomException(ErrorCode.PROJECT_PM_ONLY));

		assertThatThrownBy(() -> policy.getDraftableProject(20L, PROJECT))
			.isInstanceOf(CustomException.class);
		verify(projectActionGate, never()).require(anyLong(), anyLong(), Mockito.any());
	}

	@Test
	@DisplayName("행위 권한 판정이 거부하면 초안을 만들 수 없다(범위 없음·기능 비활성)")
	void gateDenialStopsDraft() {
		final Project project = mock(Project.class);
		when(accessPolicy.getManagedProject(PM, PROJECT)).thenReturn(project);
		Mockito.doThrow(new CustomException(ErrorCode.FEATURE_DISABLED))
			.when(projectActionGate).require(PM, PROJECT, ProjectAction.WBS_EDIT);

		assertThatThrownBy(() -> policy.getDraftableProject(PM, PROJECT))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.FEATURE_DISABLED);
		verify(phaseRepository, never()).countByProjectId(anyLong());
	}

	@Test
	@DisplayName("단계가 없으면 PHASES_NOT_AVAILABLE을 돌려준다")
	void noPhasesIsRejected() {
		final Project project = mock(Project.class);
		when(accessPolicy.getManagedProject(PM, PROJECT)).thenReturn(project);
		when(phaseRepository.countByProjectId(PROJECT)).thenReturn(0L);

		assertThatThrownBy(() -> policy.getDraftableProject(PM, PROJECT))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.PHASES_NOT_AVAILABLE);
	}
}
