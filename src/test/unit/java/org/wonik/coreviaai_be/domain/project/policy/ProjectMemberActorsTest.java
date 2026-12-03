package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class ProjectMemberActorsTest {

	@Test
	void 액터에_PM이_있으면_대표_역할은_PM이다() {
		assertThat(ProjectMemberActors.primaryOf(List.of(ProjectActor.DEVELOPER, ProjectActor.PM)))
			.isEqualTo(ProjectActor.PM);
	}

	@Test
	void PM이_없으면_가장_앞_액터가_대표_역할이다() {
		assertThat(ProjectMemberActors.primaryOf(List.of(ProjectActor.QA, ProjectActor.DEVELOPER)))
			.isEqualTo(ProjectActor.DEVELOPER);
	}

	@Test
	void 액터가_한_개면_그_액터가_대표_역할이다() {
		assertThat(ProjectMemberActors.primaryOf(List.of(ProjectActor.BUSINESS_OWNER)))
			.isEqualTo(ProjectActor.BUSINESS_OWNER);
	}

	@Test
	void 액터가_비어_있으면_거부한다() {
		assertThatThrownBy(() -> ProjectMemberActors.primaryOf(List.of()))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
	}

	@Test
	void null_액터_집합은_거부한다() {
		assertThatThrownBy(() -> ProjectMemberActors.requireNonEmpty(null))
			.isInstanceOf(CustomException.class);
	}

	@Test
	void PM_여부는_집합에_PM이_있는지로_판정한다() {
		assertThat(ProjectMemberActors.isPm(Set.of(ProjectActor.QA, ProjectActor.PM))).isTrue();
		assertThat(ProjectMemberActors.isPm(Set.of(ProjectActor.QA, ProjectActor.DEVELOPER))).isFalse();
	}
}
