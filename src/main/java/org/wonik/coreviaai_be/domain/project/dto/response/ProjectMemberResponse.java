package org.wonik.coreviaai_be.domain.project.dto.response;

import java.util.List;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectMemberResult;

/**
 * 프로젝트 멤버 한 명과 역할(멤버 목록·초대·역할 변경 응답 항목).
 *
 * @param actor             대표 역할(PM이 있으면 PM, 없으면 가장 앞 액터)
 * @param actors            맡은 액터 전체
 * @param assignedTaskCount 해당 프로젝트의 담당 작업·하위작업 수(완료 포함)
 */
public record ProjectMemberResponse(Long userId, String name, ProjectActor actor, List<ProjectActor> actors,
	long assignedTaskCount) {
	public static ProjectMemberResponse from(final ProjectMemberResult result) {
		final ProjectMember member = result.member();
		return new ProjectMemberResponse(member.getUserId(), result.name(), member.getActor(), result.actors(),
			result.assignedTaskCount());
	}
}
