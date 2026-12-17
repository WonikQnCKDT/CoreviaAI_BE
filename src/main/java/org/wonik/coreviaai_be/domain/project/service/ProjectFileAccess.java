package org.wonik.coreviaai_be.domain.project.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.common.file.CopySourceFile;
import org.wonik.coreviaai_be.common.file.ProjectFileSourceReader;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFileRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 파일 접근 판정(FR-DOC-09). 순서: 공개 범위(404 PROJECT_NOT_FOUND) → 멤버(403 PROJECT_FILE_FORBIDDEN)
 * → FILE 기능(404 FEATURE_DISABLED) → 파일(404 PROJECT_FILE_NOT_FOUND).
 * 프로젝트 파일 API와, 파일 복사의 원본 읽기(개인 파일 도메인 포함, SCRUM-207)가 같은 규칙을 쓴다.
 */
@Component
@RequiredArgsConstructor
public class ProjectFileAccess implements ProjectFileSourceReader {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectMemberRepository memberRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectFileRepository fileRepository;

	public void requireAccess(final Long userId, final Long projectId) {
		accessPolicy.getVisibleProject(userId, projectId);
		if (!memberRepository.existsByProjectIdAndUserId(projectId, userId)) {
			throw new CustomException(ErrorCode.PROJECT_FILE_FORBIDDEN);
		}
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.FILE)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
	}

	/** 삭제되지 않은 이 프로젝트의 파일. 다른 프로젝트·없는·삭제된 파일은 같은 404. */
	public ProjectFile findFile(final Long projectId, final Long fileId) {
		return fileRepository.findByIdAndProjectIdAndDeletedAtIsNull(fileId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_FILE_NOT_FOUND));
	}

	/**
	 * 복사 원본 읽기. /api/me 경로는 보안 체인이 시스템 관리자를 막지 않으므로 여기서 프로젝트 데이터 접근을 막는다
	 * (존재를 드러내지 않게 404 PROJECT_NOT_FOUND).
	 */
	@Override
	@Transactional(readOnly = true)
	public CopySourceFile readProjectFile(final Long userId, final Long projectId, final Long fileId) {
		if (accessPolicy.getViewer(userId).getSystemRole() == SystemRole.SYSTEM_ADMIN) {
			throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
		}
		requireAccess(userId, projectId);
		final ProjectFile file = findFile(projectId, fileId);
		return new CopySourceFile(file.getOriginalName(), file.getContentType(), file.getSizeBytes(), file.getFilePath());
	}
}
