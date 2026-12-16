package org.wonik.coreviaai_be.domain.risk.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectSummaryResult;
import org.wonik.coreviaai_be.domain.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.risk.dto.response.RiskTaskDetailResponse;
import org.wonik.coreviaai_be.domain.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskTaskResultRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskTaskResultRepository.JudgmentCount;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;

/** 저장된 판정을 집계한다. 별도 판정/스냅샷 저장은 없다. */
@Service
@RequiredArgsConstructor
public class RiskDashboardQueryService {
	private final ProjectAccessPolicy accessPolicy;
	private final RiskSnapshotRepository snapshots;
	private final RiskTaskResultRepository taskResults;
	private final RiskPersonLoadResultRepository personResults;

	/** ProjectQueryService가 가시성 검증한 현재 페이지 전용. 임의 프로젝트 ID를 받는 API로 노출하지 않는다. */
	@Transactional(readOnly = true)
	public Map<Long, RiskDashboardSummary> summariesForVisiblePage(final Long viewerId,
		final List<ProjectSummaryResult> visiblePage) {
		if (visiblePage.isEmpty()) {
			return Map.of();
		}
		final var viewer = accessPolicy.getViewer(viewerId);
		final Set<Long> ids = visiblePage.stream().map(p -> p.project().getId()).collect(Collectors.toSet());
		final Set<Long> fullIds = !viewer.isExternal() && viewer.getSystemRole() != SystemRole.EXECUTIVE
			? visiblePage.stream().filter(p -> p.pms().stream().anyMatch(pm -> viewerId.equals(pm.id())))
				.map(p -> p.project().getId()).collect(Collectors.toSet())
			: Set.of();
		return summarize(snapshots.findLatestForProjects(ids), fullIds);
	}

	/** 호출자는 프로젝트 및 PM 권한을 확인한 뒤 이미 선택한 스냅샷을 넘긴다. */
	RiskDashboardSummary summary(final RiskSnapshot snapshot, final boolean full) {
		return summarize(List.of(snapshot), full ? Set.of(snapshot.getProjectId()) : Set.of())
			.get(snapshot.getProjectId());
	}

	List<RiskTaskDetailResponse> tasks(final Long snapshotId) {
		return taskResults.findAllBySnapshotIdOrderByTaskIdAsc(snapshotId).stream()
			.map(RiskTaskDetailResponse::from).toList();
	}

	private Map<Long, RiskDashboardSummary> summarize(final List<RiskSnapshot> rows, final Set<Long> fullIds) {
		if (rows.isEmpty()) {
			return Map.of();
		}
		final var ids = rows.stream().map(RiskSnapshot::getId).toList();
		final var counts = taskResults.countJudgments(ids).stream()
			.collect(Collectors.groupingBy(JudgmentCount::getSnapshotId));
		final var fullSnapshotIds = rows.stream().filter(row -> fullIds.contains(row.getProjectId()))
			.map(RiskSnapshot::getId).toList();
		final Map<Long, Long> loads = fullSnapshotIds.isEmpty() ? Map.of()
			: personResults.countByJudgment(fullSnapshotIds, OverloadJudge.Judgment.OVERLOAD_RISK).stream()
				.collect(Collectors.toMap(RiskPersonLoadResultRepository.LoadCount::getSnapshotId,
					RiskPersonLoadResultRepository.LoadCount::getTotal));
		return rows.stream().collect(Collectors.toMap(RiskSnapshot::getProjectId, row -> {
			final var taskCounts = counts.getOrDefault(row.getId(), List.of());
			// 제한 권한에서 0명으로 표시하지 않는다.
			final Long overload = fullIds.contains(row.getProjectId()) ? loads.getOrDefault(row.getId(), 0L) : null;
			return new RiskDashboardSummary(row.getId(), row.getBaseDate(), row.getCalculatedAt(),
				row.getRuleVersion(), RiskScoreQueryService.displayScore(row), row.getTaskCount(),
				delay(taskCounts, DelayJudgment.DELAY_OCCURRED), delay(taskCounts, DelayJudgment.DELAY_RISK),
				delay(taskCounts, DelayJudgment.PROGRESS_BEHIND), delay(taskCounts, DelayJudgment.NORMAL),
				delay(taskCounts, DelayJudgment.COMPLETED), overload,
				impact(taskCounts, ImpactStatus.PROJECT_END), impact(taskCounts, ImpactStatus.MILESTONE),
				impact(taskCounts, ImpactStatus.SUCCESSOR), row.getProjectPlannedEnd(),
				row.getProjectExpectedEnd(), row.getProjectDelayDays());
		}));
	}

	private static long delay(final List<JudgmentCount> counts, final DelayJudgment kind) {
		return counts.stream().filter(c -> c.getDelayJudgment() == kind).mapToLong(JudgmentCount::getTotal).sum();
	}

	private static long impact(final List<JudgmentCount> counts, final ImpactStatus kind) {
		return counts.stream().filter(c -> c.getImpactStatus() == kind).mapToLong(JudgmentCount::getTotal).sum();
	}
}
