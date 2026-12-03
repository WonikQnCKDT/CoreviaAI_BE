package org.wonik.coreviaai_be.domain.project.policy;

import java.util.Collection;
import java.util.Comparator;
import java.util.Set;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 멤버의 액터 집합 규칙(FR-PRJ-04). 대표 역할(project_members.actor)은 PM이 있으면 PM, 없으면 가장 앞 액터로 정한다.
 * PM 판정은 액터 집합에 PM이 있는지로 한다(복수 PM, 3.2).
 */
public final class ProjectMemberActors {

	private ProjectMemberActors() {
	}

	/** 멤버는 최소 한 개의 액터를 가져야 한다. 비어 있으면 거부한다. */
	public static void requireNonEmpty(final Collection<ProjectActor> actors) {
		if (actors == null || actors.isEmpty()) {
			throw new CustomException(ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
		}
	}

	public static ProjectActor primaryOf(final Collection<ProjectActor> actors) {
		requireNonEmpty(actors);
		if (actors.contains(ProjectActor.PM)) {
			return ProjectActor.PM;
		}
		return actors.stream().min(Comparator.naturalOrder()).orElseThrow();
	}

	public static boolean isPm(final Set<ProjectActor> actors) {
		return actors.contains(ProjectActor.PM);
	}
}
