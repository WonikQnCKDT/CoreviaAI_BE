package org.wonik.coreviaai_be.domain.management.risk.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDetectionListResponse;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskDetection;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskDetectionType;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskRunStatus;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskAnalysisRunRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskDetectionRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;

import lombok.RequiredArgsConstructor;

/** Read-only delay results from the latest successful analysis visible to the caller. */
@Service
@RequiredArgsConstructor
public class RiskDetectionQueryService {
	private final ProjectAccessPolicy accessPolicy;
	private final RiskAnalysisRunRepository runRepository;
	private final RiskDetectionRepository detectionRepository;
	private final WbsTaskRepository taskRepository;
	private final MilestoneRepository milestoneRepository;

	@Transactional(readOnly = true)
	public RiskDetectionListResponse findDelays(final Long viewerId, final Long projectId) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final var run = runRepository.findFirstByStatusOrderByRunDateDesc(RiskRunStatus.SUCCEEDED).orElse(null);
		if (run == null) {
			return new RiskDetectionListResponse(null, List.of());
		}
		final List<RiskDetection> detections = detectionRepository
			.findAllByRunIdAndProjectIdAndDetectionTypeOrderByTargetIdAsc(run.getId(), projectId, RiskDetectionType.DELAY);
		final Map<Long, String> taskNames = taskRepository.findAllById(detections.stream()
			.filter(row -> row.getTargetType() == RiskTargetType.TASK).map(RiskDetection::getTargetId).distinct().toList())
			.stream().filter(task -> task.getProjectId().equals(projectId))
			.collect(Collectors.toMap(WbsTask::getId, WbsTask::getName));
		final Map<Long, String> milestoneNames = milestoneRepository.findAllById(detections.stream()
			.filter(row -> row.getTargetType() == RiskTargetType.MILESTONE).map(RiskDetection::getTargetId).distinct().toList())
			.stream().filter(milestone -> milestone.getProjectId().equals(projectId))
			.collect(Collectors.toMap(Milestone::getId, Milestone::getName));
		final List<RiskDetectionListResponse.Item> items = detections.stream().map(row -> {
			final String name = row.getTargetType() == RiskTargetType.TASK
				? taskNames.get(row.getTargetId()) : milestoneNames.get(row.getTargetId());
			return RiskDetectionListResponse.Item.of(row, name);
		}).toList();
		return new RiskDetectionListResponse(run.getRunDate(), items);
	}
}
