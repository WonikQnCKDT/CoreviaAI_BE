package org.wonik.coreviaai_be.domain.management.risk.recalc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskBaseline;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskBaselineRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskWbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.Milestone;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsDependencyRepository;

import lombok.RequiredArgsConstructor;

/**
 * DB 상태를 엔진 입력(RiskInput)으로 바꾼다. 엔진은 이 클래스를 모른다.
 *
 * 규칙(구현 결정, 확인 필요):
 * - 하위 작업(다른 작업의 상위인 작업)은 계산에서 뺀다. 상위 작업의 공수를 이중 계산하지 않기 위해서다.
 * - 종료일이 없거나 시작일보다 이른 작업은 지표를 계산할 수 없어 뺀다.
 * - 프로젝트 계획 종료일이 없으면 계산 대상 업무의 가장 늦은 종료일을 쓴다.
 * - 담당자 과부하는 담당자가 맡은 활성 프로젝트 전부를 합산한다.
 */
@Service
@RequiredArgsConstructor
public class RiskInputLoader {

	private static final Set<ProjectStatus> EXCLUDED_STATUSES =
		EnumSet.of(ProjectStatus.COMPLETED, ProjectStatus.CANCELLED);

	private final ProjectRepository projectRepository;
	private final RiskWbsTaskRepository wbsTaskRepository;
	private final WbsDependencyRepository dependencyRepository;
	private final MilestoneRepository milestoneRepository;
	private final MilestoneTaskRepository milestoneTaskRepository;
	private final RiskBaselineRepository baselineRepository;

	@Transactional(readOnly = true)
	public Optional<RiskInput> load(final long projectId, final LocalDate baseDate) {
		final Optional<Project> project = projectRepository.findById(projectId).filter(this::isActive);
		if (project.isEmpty()) {
			return Optional.empty();
		}

		final List<TaskInput> projectTasks = calculableLeaves(wbsTaskRepository.findAllByProjectIdIn(List.of(projectId)));
		final ApprovedPlan approvedPlan = baselineRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
			.map(RiskBaseline::toApprovedPlan).orElse(null);
		if (projectTasks.isEmpty() && approvedPlan == null) {
			return Optional.empty();
		}

		final LocalDate plannedEnd = Optional.ofNullable(project.get().getEndDate())
			.orElseGet(() -> projectTasks.stream().map(TaskInput::endDate).max(LocalDate::compareTo)
				.orElseGet(() -> approvedPlan.plannedEnd()));

		final List<TaskInput> personTasks = personTasks(projectId, projectTasks);

		return Optional.of(new RiskInput(
			projectId,
			plannedEnd,
			baseDate,
			projectTasks,
			personTasks,
			dependencies(projectId),
			milestones(projectId),
			approvedPlan));
	}

	/** 담당자가 맡은 활성 프로젝트들의 계산 대상 업무. 이 프로젝트 업무도 포함한다. */
	private List<TaskInput> personTasks(final long projectId, final List<TaskInput> projectTasks) {
		final Set<Long> assignees = projectTasks.stream()
			.flatMap(task -> task.assigneeIds().stream())
			.collect(Collectors.toSet());

		final Set<Long> candidateProjectIds = new TreeSet<>();
		candidateProjectIds.add(projectId);
		if (!assignees.isEmpty()) {
			wbsTaskRepository.findAllByAssigneeUserIdsIn(assignees)
				.forEach(task -> candidateProjectIds.add(task.getProjectId()));
		}

		return activeCalculableTasks(candidateProjectIds);
	}

	/** 내 업무 공수 전망: 본인 배정 활성 프로젝트의 말단 업무만 반환한다. */
	@Transactional(readOnly = true)
	public List<TaskInput> loadPersonTasks(final long personId) {
		final Set<Long> candidateIds = wbsTaskRepository.findAllByAssigneeUserIdsIn(List.of(personId)).stream()
			.map(WbsTask::getProjectId).collect(Collectors.toSet());
		if (candidateIds.isEmpty()) {
			return List.of();
		}
		return activeCalculableTasks(candidateIds).stream()
			.filter(task -> task.assigneeIds().contains(personId)).toList();
	}

	private List<TaskInput> activeCalculableTasks(final Collection<Long> candidateProjectIds) {
		final Set<Long> activeIds = new TreeSet<>();
		for (final Project project : projectRepository.findAllById(candidateProjectIds)) {
			if (isActive(project)) {
				activeIds.add(project.getId());
			}
		}
		return activeIds.isEmpty() ? List.of() : calculableLeaves(wbsTaskRepository.findAllByProjectIdIn(activeIds));
	}

	private List<DependencyInput> dependencies(final long projectId) {
		return dependencyRepository.findAllByProjectIdOrderByIdAsc(projectId).stream()
			.map(dep -> new DependencyInput(dep.getPredecessorTaskId(), dep.getSuccessorTaskId()))
			.toList();
	}

	private List<MilestoneInput> milestones(final long projectId) {
		final List<Milestone> milestones = milestoneRepository.findAllByProjectIdOrderByTargetDateAscIdAsc(projectId);
		if (milestones.isEmpty()) {
			return List.of();
		}
		final List<Long> milestoneIds = milestones.stream().map(Milestone::getId).toList();
		final Map<Long, Set<Long>> linked = new HashMap<>();
		milestoneTaskRepository.findLinkedTasks(milestoneIds).forEach(row ->
			linked.computeIfAbsent(row.milestoneId(), key -> new HashSet<>()).add(row.taskId()));
		return milestones.stream()
			.map(milestone -> new MilestoneInput(
				milestone.getId(),
				milestone.getTargetDate(),
				linked.getOrDefault(milestone.getId(), Set.of())))
			.toList();
	}

	/** 하위 작업이 아니고 종료일이 있는 작업만 엔진 입력으로 바꾼다. */
	private static List<TaskInput> calculableLeaves(final Collection<WbsTask> rows) {
		final Set<Long> parentIds = rows.stream()
			.map(WbsTask::getParentTaskId)
			.filter(Objects::nonNull)
			.collect(Collectors.toSet());
		final List<TaskInput> result = new ArrayList<>();
		for (final WbsTask task : rows) {
			if (parentIds.contains(task.getId())) {
				continue;
			}
			if (task.getEndDate() == null || task.getEndDate().isBefore(task.getStartDate())) {
				continue;
			}
			result.add(new TaskInput(
				task.getId(),
				task.getProjectId(),
				task.getAssigneeUserIds(),
				task.getStartDate(),
				task.getEndDate(),
				task.getEstimatedEffort(),
				task.getProgress(),
				task.getStatus() == WbsTaskStatus.DONE));
		}
		return result;
	}

	private boolean isActive(final Project project) {
		return project.getDeletedAt() == null && !EXCLUDED_STATUSES.contains(project.getStatus());
	}
}
