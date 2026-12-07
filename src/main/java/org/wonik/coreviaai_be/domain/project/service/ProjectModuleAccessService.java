package org.wonik.coreviaai_be.domain.project.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 아직 별도 자원 API가 없는 기능 모듈의 진입점(FR-PRJ-06).
 * 기능이 꺼져 있으면 404 FEATURE_DISABLED. 켜져 있으면 빈 목록이다. 본문 저장은 각 기능 이슈가 채운다.
 */
@Service
@RequiredArgsConstructor
public class ProjectModuleAccessService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectFeatureAssignmentRepository featureRepository;

	@Transactional(readOnly = true)
	public List<Long> view(final Long viewerId, final Long projectId, final ProjectFeature feature) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, feature)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		return List.of();
	}
}
