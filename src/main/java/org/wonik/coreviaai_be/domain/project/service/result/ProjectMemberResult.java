package org.wonik.coreviaai_be.domain.project.service.result;

import java.util.List;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/**
 * 프로젝트 멤버 목록 한 항목. 이름은 화면 표시용으로 서비스가 채운다(없는 사용자면 null).
 *
 * @param assignedTaskCount 담당 업무 수(FR-PRJ-04 인수 기준)
 * @param actors            맡은 액터 집합(정렬됨). 대표 역할은 member.getActor()다.
 */
public record ProjectMemberResult(ProjectMember member, String name, long assignedTaskCount, List<ProjectActor> actors) {
}
