package org.wonik.coreviaai_be.domain.project.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectCommand;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;

class ProjectCreateFingerprintTest {

	@Test
	void sameContentWithDifferentSetInsertionOrderHasSameFingerprint() {
		final CreateProjectCommand ascending = command(
			" 신규 프로젝트 ",
			new LinkedHashSet<>(List.of(ProjectActor.DEVELOPER, ProjectActor.QA)),
			new LinkedHashSet<>(List.of(ProjectFeature.WBS, ProjectFeature.BOARD)),
			List.of(new InitialMember(7L, new LinkedHashSet<>(List.of(ProjectActor.QA, ProjectActor.DEVELOPER)))),
			List.of("기획", "개발")
		);
		final CreateProjectCommand reversed = command(
			"신규 프로젝트",
			new LinkedHashSet<>(List.of(ProjectActor.QA, ProjectActor.DEVELOPER)),
			new LinkedHashSet<>(List.of(ProjectFeature.BOARD, ProjectFeature.WBS)),
			List.of(new InitialMember(7L, new LinkedHashSet<>(List.of(ProjectActor.DEVELOPER, ProjectActor.QA)))),
			List.of("기획", "개발")
		);
		assertThat(ProjectCreateFingerprint.of(ascending)).isEqualTo(ProjectCreateFingerprint.of(reversed));
	}

	@Test
	void changedActorsFeaturesMembersOrPhaseOrderChangeTheFingerprint() {
		final String base = ProjectCreateFingerprint.of(command(
			"신규 프로젝트",
			Set.of(ProjectActor.DEVELOPER),
			Set.of(ProjectFeature.WBS),
			List.of(new InitialMember(7L, Set.of(ProjectActor.QA))),
			List.of("기획", "개발")
		));
		assertThat(ProjectCreateFingerprint.of(command("신규 프로젝트", Set.of(ProjectActor.QA),
			Set.of(ProjectFeature.WBS), List.of(new InitialMember(7L, Set.of(ProjectActor.QA))),
			List.of("기획", "개발")))).isNotEqualTo(base);
		assertThat(ProjectCreateFingerprint.of(command("신규 프로젝트", Set.of(ProjectActor.DEVELOPER),
			Set.of(ProjectFeature.BOARD), List.of(new InitialMember(7L, Set.of(ProjectActor.QA))),
			List.of("기획", "개발")))).isNotEqualTo(base);
		assertThat(ProjectCreateFingerprint.of(command("신규 프로젝트", Set.of(ProjectActor.DEVELOPER),
			Set.of(ProjectFeature.WBS), List.of(new InitialMember(8L, Set.of(ProjectActor.QA))),
			List.of("기획", "개발")))).isNotEqualTo(base);
		assertThat(ProjectCreateFingerprint.of(command("신규 프로젝트", Set.of(ProjectActor.DEVELOPER),
			Set.of(ProjectFeature.WBS), List.of(new InitialMember(7L, Set.of(ProjectActor.QA))),
			List.of("개발", "기획")))).isNotEqualTo(base);
	}

	private static CreateProjectCommand command(
		final String name,
		final Set<ProjectActor> actors,
		final Set<ProjectFeature> features,
		final List<InitialMember> members,
		final List<String> phases
	) {
		return new CreateProjectCommand(name, "PRJ-001", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
			List.of(1L, 2L), null, null, null, phases, null, actors, features, members, ProjectActor.PM);
	}
}
