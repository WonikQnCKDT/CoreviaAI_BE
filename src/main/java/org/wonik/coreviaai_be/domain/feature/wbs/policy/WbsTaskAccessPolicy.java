package org.wonik.coreviaai_be.domain.feature.wbs.policy;

import java.util.Collection;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;

import static org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope.ALL;

/**
 * 계층형 WBS(FR-WBS-01) 접근 판정. 판정 순서는 04. WBS·일정 API 공통 규칙을 따른다.
 * <ol>
 *   <li>볼 수 없는 프로젝트는 404 PROJECT_NOT_FOUND(존재 비노출, ProjectAccessPolicy 재사용)</li>
 *   <li>API가 쓰는 기능 모듈을 끈 프로젝트는 404 FEATURE_DISABLED(FR-PRJ-06: 사용하지 않는 모듈은 메뉴에 없음).
 *       WBS API는 WBS, 칸반 보드 API는 KANBAN, 업무 상세·이력 API는 WBS·KANBAN 중 하나(두 화면에서 같은 업무를 열기 때문)</li>
 *   <li>변경은 역할에 따라 403(WbsEditor)</li>
 * </ol>
 * 볼 수 있는 사용자(멤버, 공개 범위 열람자, 소속 범위 경영진)는 모두 WBS 전체를 조회할 수 있다(3.2 공통 규칙).
 * 시스템 관리자는 보안 설정에서 /api/projects/**가 이미 차단된다.
 */
@Component
@RequiredArgsConstructor
public class WbsTaskAccessPolicy {

	/** WBS API(FR-WBS-01·04, AI 초안). */
	public static final Set<ProjectFeature> WBS_FEATURES = Set.of(ProjectFeature.WBS);
	/** 칸반 보드 API(FR-TSK-02). */
	public static final Set<ProjectFeature> BOARD_FEATURES = Set.of(ProjectFeature.KANBAN);
	/** 업무 상세·이력 API(FR-TSK-01). WBS 화면과 칸반 카드 어느 쪽에서도 연다. */
	public static final Set<ProjectFeature> TASK_FEATURES = Set.of(ProjectFeature.WBS, ProjectFeature.KANBAN);

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectRepository projectRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectActionGate projectActionGate;

	public Project getReadableProject(final Long userId, final Long projectId) {
		return getReadableProject(userId, projectId, WBS_FEATURES);
	}

	/** features 중 하나라도 켜져 있어야 한다. */
	public Project getReadableProject(final Long userId, final Long projectId, final Collection<ProjectFeature> features) {
		final Project project = accessPolicy.getVisibleProject(userId, projectId);
		if (!featureRepository.existsByProjectIdAndFeatureIn(projectId, features)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		return project;
	}

	/**
	 * 변경 전에 프로젝트 행을 잠근다(PESSIMISTIC_WRITE). 판정(NFR-05 1~4단계)을 먼저 하고 잠가 볼 수 없거나
	 * 권한이 없는 사용자는 잠금을 잡지 않는다. 이어서 업무 규칙(담당 여부)은 WbsEditor가 확인한다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public WbsEditor getEditor(final Long userId, final Long projectId, final ProjectAction action) {
		return getEditor(userId, projectId, action, WBS_FEATURES);
	}

	/** 칸반 카드 이동·컬럼 관리도 같은 프로젝트 행 잠금으로 WBS 변경과 차례로 처리한다(컬럼 삭제와 카드 이동·작업 등록의 경쟁 방지). */
	@Transactional(propagation = Propagation.MANDATORY)
	public WbsEditor getEditor(final Long userId, final Long projectId, final ProjectAction action,
		final Collection<ProjectFeature> features) {
		getReadableProject(userId, projectId, features);
		final ProjectPermissionScope scope = projectActionGate.require(userId, projectId, action);
		final Project locked = projectRepository.findByIdForUpdate(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		final Set<ProjectActor> actors = Set.copyOf(projectActionGate.actorsOf(userId, projectId));
		return new WbsEditor(locked, userId, actors, scope);
	}

	/** 캘린더 업무 등록은 캘린더 이벤트와 같은 프로젝트 편집 권한 및 CALENDAR 기능으로 판정한다. */
	@Transactional(propagation = Propagation.MANDATORY)
	public WbsEditor getCalendarTaskEditor(final Long userId, final Long projectId) {
		final Project project = accessPolicy.getVisibleProject(userId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.CALENDAR)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		accessPolicy.requireWritable(project);
		final Project locked = projectRepository.findByIdForUpdate(projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		final Set<ProjectActor> actors = Set.copyOf(projectActionGate.actorsOf(userId, projectId));
		return new WbsEditor(locked, userId, actors, ALL);
	}
}
