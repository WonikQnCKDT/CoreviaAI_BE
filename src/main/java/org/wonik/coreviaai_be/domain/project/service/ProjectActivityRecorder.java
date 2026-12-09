package org.wonik.coreviaai_be.domain.project.service;

import java.time.Clock;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;

/** Updates the lifecycle activity marker in the same transaction as a project content change. */
@Component
@RequiredArgsConstructor
public class ProjectActivityRecorder {
	private final ProjectRepository projects;
	private final Clock clock;

	@Transactional
	public void record(final Long projectId) {
		projects.findById(projectId).ifPresent(project -> project.recordActivity(clock.instant()));
	}
}
