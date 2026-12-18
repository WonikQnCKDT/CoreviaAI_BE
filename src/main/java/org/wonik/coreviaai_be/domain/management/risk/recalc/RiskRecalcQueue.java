package org.wonik.coreviaai_be.domain.management.risk.recalc;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RecalcReason;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskRecalcRequestRepository;

import lombok.RequiredArgsConstructor;

/** 재계산 대기열에 넣는 진입점. */
@Service
@RequiredArgsConstructor
public class RiskRecalcQueue {

	private static final Set<ProjectStatus> EXCLUDED_STATUSES =
		EnumSet.of(ProjectStatus.COMPLETED, ProjectStatus.CANCELLED);

	private final RiskRecalcRequestRepository requestRepository;
	private final ProjectFeatureAssignmentRepository featureAssignmentRepository;
	private final ProjectRepository projectRepository;
	private final Clock clock;

	/**
	 * 업무·의존관계·마일스톤 변경과 같은 트랜잭션에서만 호출한다.
	 * 바깥 트랜잭션이 없으면 실패하도록 MANDATORY로 둔다. 그래야 변경이 롤백되면 요청도 함께 사라진다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void enqueueInputChanged(final long projectId) {
		requestRepository.upsert(projectId, RecalcReason.INPUT_CHANGED.name(), clock.instant());
	}

	/** 매일 배치용. WBS 기능이 켜져 있고 종료·취소되지 않은 프로젝트 전부를 넣는다. */
	@Transactional
	public int enqueueDailyBatch() {
		final var now = clock.instant();
		int count = 0;
		for (final Long projectId : activeWbsProjectIds()) {
			requestRepository.upsert(projectId, RecalcReason.DAILY_BATCH.name(), now);
			count++;
		}
		return count;
	}

	private Set<Long> activeWbsProjectIds() {
		final Set<Long> ids = featureAssignmentRepository.findAllByFeature(ProjectFeature.WBS).stream()
			.map(assignment -> assignment.getProjectId())
			.collect(Collectors.toCollection(TreeSet::new));
		final Set<Long> active = new TreeSet<>();
		for (final Project project : projectRepository.findAllById(ids)) {
			if (project.getDeletedAt() == null && !EXCLUDED_STATUSES.contains(project.getStatus())) {
				active.add(project.getId());
			}
		}
		return active;
	}
}
