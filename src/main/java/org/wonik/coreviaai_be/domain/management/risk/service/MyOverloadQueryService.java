package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.MyOverloadResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.MyOverloadResponse.TaskDemand;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.OverloadPeriodResponse.Status;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.OverloadIndicators;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@Service
@RequiredArgsConstructor
public class MyOverloadQueryService {
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private final ProjectAccessPolicy accessPolicy;
	private final ProjectRepository projects;
	private final RiskInputLoader inputs;
	private final Clock clock;

	@Transactional(readOnly = true)
	public MyOverloadResponse find(final Long userId, final LocalDate requestedStart, final LocalDate requestedEnd) {
		final var viewer = accessPolicy.getViewer(userId);
		if (viewer.getSystemRole() == SystemRole.SYSTEM_ADMIN) {
			throw new CustomException(ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
		}
		final var at = clock.instant();
		final var today = LocalDate.ofInstant(at, BUSINESS_ZONE);
		final var base = today.minusDays(1);
		final var defaultStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		final var start = requestedStart == null && requestedEnd == null ? defaultStart : requestedStart;
		final var end = requestedStart == null && requestedEnd == null ? defaultStart.plusDays(6) : requestedEnd;
		OverloadPeriodQueryService.validatePeriod(start, end);
		final var days = OverloadIndicators.analysisDays(base, start, end);
		final var effectiveStart = days.isEmpty() ? null : days.get(0);
		final var effectiveEnd = days.isEmpty() ? null : days.get(days.size() - 1);
		if (days.isEmpty()) {
			return new MyOverloadResponse(base, at, start, end, null, null, 0,
				Status.NO_REMAINING_WORKDAYS, OverloadQueryService.THRESHOLD_PERCENT,
				null, null, null, null, null, List.of(), false);
		}
		final var tasks = inputs.loadPersonTasks(userId);
		if (tasks.isEmpty()) {
			return new MyOverloadResponse(base, at, start, end, effectiveStart, effectiveEnd, days.size(),
				Status.NO_INPUT, OverloadQueryService.THRESHOLD_PERCENT,
				null, null, null, null, null, List.of(), false);
		}
		final var load = OverloadIndicators.computeForPeriod(userId, base, tasks, start, end);
		final var daySet = Set.copyOf(days);
		final var demands = tasks.stream()
			.map(t -> new TaskDemand(t.projectId(), t.id(),
				OverloadIndicators.taskDemandInPeriod(userId, t, base, daySet)))
			.filter(t -> t.requiredMd().signum() > 0)
			.sorted(java.util.Comparator.comparing(TaskDemand::projectId).thenComparing(TaskDemand::taskId))
			.toList();
		// 공수 총합은 공식 엔진과 같은 전체 배정 업무를 사용하되 열람 불가 프로젝트의 식별자는 숨긴다.
		final var ids = demands.stream().map(TaskDemand::projectId).collect(Collectors.toSet());
		final var visible = ids.isEmpty() ? Set.<Long>of() : projects.findAllById(ids).stream()
			.filter(p -> accessPolicy.isVisibleTo(viewer, p)).map(p -> p.getId()).collect(Collectors.toSet());
		final var visibleDemands = demands.stream().filter(t -> visible.contains(t.projectId())).toList();
		return new MyOverloadResponse(base, at, start, end, effectiveStart, effectiveEnd, days.size(),
			Status.READY, OverloadQueryService.THRESHOLD_PERCENT, load.w01(), load.w02(), load.w03(),
			load.w04(), OverloadJudge.judge(load.w03()), visibleDemands, visibleDemands.size() != demands.size());
	}
}
