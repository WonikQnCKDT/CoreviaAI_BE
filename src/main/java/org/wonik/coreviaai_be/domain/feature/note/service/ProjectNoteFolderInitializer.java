package org.wonik.coreviaai_be.domain.feature.note.service;

import java.util.List;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.structure.ProjectDefaultDataInitializer;

import lombok.RequiredArgsConstructor;

/** Creates the shared project note tree inside the project creation transaction. */
@Component
@RequiredArgsConstructor
public class ProjectNoteFolderInitializer implements ProjectDefaultDataInitializer {

	private static final List<String> DEFAULT_FOLDERS = List.of("업무일지", "회의록", "주간보고서", "진행보고서");

	private final ProjectFeatureAssignmentRepository featureRepository;
	private final NoteFolderRepository folderRepository;

	@Override
	public void initialize(final Project project) {
		if (!featureRepository.existsByProjectIdAndFeature(project.getId(), ProjectFeature.NOTE)
			|| folderRepository.existsByProjectIdAndParentIdIsNullAndDefaultFolderTrue(project.getId())) {
			return;
		}
		final NoteFolder projectFolder = folderRepository.saveAndFlush(
			NoteFolder.project(project.getCreatedBy(), project.getId(), null, project.getName(), 0, true));
		int order = 0;
		for (final String name : DEFAULT_FOLDERS) {
			folderRepository.save(NoteFolder.project(project.getCreatedBy(), project.getId(), projectFolder.getId(),
				name, order++, true));
		}
	}
}