package org.wonik.coreviaai_be.domain.project.service.result;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;

/**
 * 프로젝트 상세의 평평한 스냅샷. 프로젝트 생성의 멱등 재전송에 최초 응답을 저장하므로 엔티티를 담지 않는다.
 * 응답 DTO 변환은 컨트롤러가 {@code ProjectDetailResponse.from}으로 한다.
 */
public record ProjectDetailSnapshot(
	Long id,
	String code,
	String name,
	ProjectStatus status,
	LocalDate startDate,
	LocalDate endDate,
	List<NamedRef> departments,
	ProjectVisibility visibility,
	Long templateId,
	Methodology methodology,
	DepartmentType departmentType,
	List<NamedRef> pms,
	Long createdBy,
	List<ProjectActor> actors,
	List<ProjectFeature> features,
	int progress,
	Instant createdAt,
	Instant updatedAt,
	Instant lastActivityAt,
	Instant archivedAt,
	long version
) {

	public static ProjectDetailSnapshot from(final ProjectDetailResult result) {
		final var project = result.project();
		return new ProjectDetailSnapshot(
			project.getId(),
			project.getCode(),
			project.getName(),
			project.getStatus(),
			project.getStartDate(),
			project.getEndDate(),
			result.departments(),
			project.getVisibility(),
			project.getTemplateId(),
			project.getMethodology(),
			project.getDepartmentType(),
			result.pms(),
			project.getCreatedBy(),
			result.actors(),
			result.features(),
			result.progress(),
			project.getCreatedAt(),
			project.getUpdatedAt(),
			project.getLastActivityAt(),
			project.getArchivedAt(),
			project.getVersion()
		);
	}
}
