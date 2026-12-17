package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse.Assignee;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse.Status;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge.Judgment;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.Scope;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 기간 선택은 조회용 전망만 바꾼다. 스냅샷·점수·재계산 큐를 변경하지 않는다. */
@Service
@RequiredArgsConstructor
public class OverloadPeriodQueryService {

	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private static final int MAX_DAYS = 90;

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectFeatureAssignmentRepository features;
	private final OverloadQueryService overloadQueryService;
	private final RiskInputLoader inputLoader;
	private final Clock clock;

	@Transactional(readOnly = true)
	public OverloadPeriodResponse find(final Long viewerId, final Long projectId,
		final LocalDate startDate, final LocalDate endDate) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final var viewer = accessPolicy.getViewer(viewerId);
		final Scope scope = overloadQueryService.resolveScope(viewer, viewerId, projectId);
		if (!features.existsByProjectIdAndFeature(projectId, ProjectFeature.WBS)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
		validatePeriod(startDate, endDate);

		final Instant calculatedAt = clock.instant();
		final LocalDate baseDate = calculatedAt.atZone(BUSINESS_ZONE).toLocalDate().minusDays(1);
		final var days = OverloadIndicators.analysisDays(baseDate, startDate, endDate);
		if (days.isEmpty()) {
			return empty(projectId, scope, baseDate, calculatedAt, startDate, endDate, days,
				Status.NO_REMAINING_WORKDAYS);
		}

		final var input = inputLoader.load(projectId, baseDate).orElse(null);
		if (input == null) {
			return empty(projectId, scope, baseDate, calculatedAt, startDate, endDate, days, Status.NO_INPUT);
		}
		// 대상 프로젝트의 업무에 배정된 사람만 표시한다. 필요 공수는 그 사람의 모든 활성 프로젝트를 합산한다.
		final List<Long> ids = input.projectTasks().stream().flatMap(task -> task.assigneeIds().stream())
			.distinct().sorted().toList();
		if (ids.isEmpty()) {
			return empty(projectId, scope, baseDate, calculatedAt, startDate, endDate, days, Status.NO_INPUT);
		}
		final var loads = ids.stream().map(id -> {
			final var load = OverloadIndicators.computeForPeriod(id, baseDate, input.personTasks(), startDate, endDate);
			return new CalculatedLoad(id, load, OverloadJudge.judge(load.w03()));
		}).toList();
		final var overloadedIds = loads.stream().filter(load -> load.judgment() == Judgment.OVERLOAD_RISK)
			.map(CalculatedLoad::personId).toList();

		if (scope == Scope.DEPARTMENTS) {
			// 기존 과부하 조회와 동일하게 소속 범위 부서의 위험 인원만 공개한다.
			final var departments = overloadQueryService.departmentsOf(viewer, overloadedIds);
			final int count = departments.stream().mapToInt(row -> row.overloadedCount()).sum();
			return new OverloadPeriodResponse(projectId, scope, baseDate, calculatedAt, startDate, endDate,
				days.get(0), days.get(days.size() - 1), days.size(), Status.READY,
				OverloadQueryService.THRESHOLD_PERCENT, null, count, List.of(), departments);
		}
		final var users = overloadQueryService.usersById(ids);
		final var rows = loads.stream().map(row -> {
			final var user = users.get(row.personId());
			final var values = row.load();
			return new Assignee(row.personId(), user == null ? null : user.getName(), values.w01(), values.w02(),
				values.w03(), values.w04(), row.judgment());
		}).sorted(Comparator.comparing(Assignee::loadPct, Comparator.reverseOrder())
			.thenComparing(Assignee::excessMd, Comparator.reverseOrder()).thenComparing(Assignee::userId)).toList();
		return new OverloadPeriodResponse(projectId, scope, baseDate, calculatedAt, startDate, endDate,
			days.get(0), days.get(days.size() - 1), days.size(), Status.READY,
			OverloadQueryService.THRESHOLD_PERCENT, rows.size(), overloadedIds.size(), rows, List.of());
	}

	static void validatePeriod(final LocalDate startDate, final LocalDate endDate) {
		if (startDate == null || endDate == null || startDate.isAfter(endDate)
			|| startDate.getYear() < 1 || endDate.getYear() > 9999
			|| ChronoUnit.DAYS.between(startDate, endDate) >= MAX_DAYS) {
			throw new CustomException(ErrorCode.INVALID_RISK_ANALYSIS_PERIOD);
		}
	}

	private static OverloadPeriodResponse empty(final Long projectId, final Scope scope, final LocalDate baseDate,
		final Instant calculatedAt, final LocalDate startDate, final LocalDate endDate,
		final List<LocalDate> days, final Status status) {
		return new OverloadPeriodResponse(projectId, scope, baseDate, calculatedAt, startDate, endDate,
			days.isEmpty() ? null : days.get(0), days.isEmpty() ? null : days.get(days.size() - 1),
			days.size(), status, OverloadQueryService.THRESHOLD_PERCENT, null, null, List.of(), List.of());
	}

	private record CalculatedLoad(Long personId, OverloadIndicators.PersonLoad load, Judgment judgment) {
	}
}
