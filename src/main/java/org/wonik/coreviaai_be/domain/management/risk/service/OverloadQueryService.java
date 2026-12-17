package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.organization.department.entity.Department;
import org.wonik.coreviaai_be.domain.organization.department.repository.DepartmentRepository;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectVisibilityPolicy;
import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.AssigneeLoad;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.DepartmentLoad;
import org.wonik.coreviaai_be.domain.management.risk.service.result.OverloadView.Scope;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 프로젝트의 최신 스냅샷에서 인력 편중을 권한에 맞게 돌려준다(FR-AIR-03, 권한 매트릭스 3.3).
 * 담당자별 값은 PM과 시스템 관리자만 본다. 경영진은 소속 범위 부서의 편중 인원 수만 본다.
 * 그 밖의 역할은 조회할 수 없다. 편중 기준은 부하율 100%(W03 > 0)다.
 */
@Service
@RequiredArgsConstructor
public class OverloadQueryService {

	static final String UNAFFILIATED_DEPARTMENT_NAME = "소속 없음";
	static final int THRESHOLD_PERCENT = 100;

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectVisibilityPolicy visibilityPolicy;
	private final ProjectRiskLatestRepository latestRepository;
	private final RiskSnapshotRepository snapshotRepository;
	private final RiskPersonLoadResultRepository personLoadRepository;
	private final UserRepository userRepository;
	private final DepartmentRepository departmentRepository;

	@Transactional(readOnly = true)
	public OverloadView find(final Long viewerId, final Long projectId) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final User viewer = accessPolicy.getViewer(viewerId);
		final Scope scope = resolveScope(viewer, viewerId, projectId);

		final Optional<ProjectRiskLatest> latest = latestRepository.findById(projectId);
		if (latest.isEmpty()) {
			return OverloadView.empty(scope, THRESHOLD_PERCENT);
		}
		final var snapshot = snapshotRepository.findById(latest.get().getSnapshotId()).orElseThrow();
		final List<RiskPersonLoadResult> overloaded = personLoadRepository
			.findAllBySnapshotIdOrderByPersonIdAsc(snapshot.getId()).stream()
			.filter(row -> row.getJudgment() == OverloadJudge.Judgment.OVERLOAD_RISK)
			.toList();

		if (scope == Scope.DEPARTMENTS) {
			return new OverloadView(scope, THRESHOLD_PERCENT, snapshot.getBaseDate(), List.of(),
				departmentsOf(viewer, overloaded));
		}
		return new OverloadView(scope, THRESHOLD_PERCENT, snapshot.getBaseDate(), assigneesOf(overloaded), List.of());
	}

	private Scope resolveScope(final User viewer, final Long viewerId, final Long projectId) {
		if (viewer.getSystemRole() == SystemRole.EXECUTIVE) {
			return Scope.DEPARTMENTS;
		}
		if (viewer.getSystemRole() == SystemRole.SYSTEM_ADMIN || accessPolicy.isPm(viewerId, projectId)) {
			return Scope.ASSIGNEES;
		}
		throw new CustomException(ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
	}

	private List<AssigneeLoad> assigneesOf(final List<RiskPersonLoadResult> rows) {
		if (rows.isEmpty()) {
			return List.of();
		}
		final Map<Long, User> users = usersById(rows.stream().map(RiskPersonLoadResult::getPersonId).toList());
		final List<AssigneeLoad> loads = new ArrayList<>();
		for (final RiskPersonLoadResult row : rows) {
			final User user = users.get(row.getPersonId());
			// 부하율이 없는 행(가용 공수 0)은 화면에 비율을 줄 수 없어 뺀다
			if (user == null || row.getW04() == null) {
				continue;
			}
			loads.add(new AssigneeLoad(
				user.getId(),
				user.getName(),
				row.getW04(),
				row.getW01(),
				row.getW02().intValue()));
		}
		loads.sort(Comparator.comparing(AssigneeLoad::userId));
		return loads;
	}

	private List<DepartmentLoad> departmentsOf(final User executive, final List<RiskPersonLoadResult> rows) {
		if (rows.isEmpty()) {
			return List.of();
		}
		final Set<Long> scope = visibilityPolicy.executiveScope(executive.getDepartmentId());
		final Map<Long, User> users = usersById(rows.stream().map(RiskPersonLoadResult::getPersonId).toList());
		final Map<Long, Integer> counts = new HashMap<>();
		int unaffiliated = 0;
		for (final RiskPersonLoadResult row : rows) {
			final User user = users.get(row.getPersonId());
			if (user == null) {
				continue;
			}
			final Long departmentId = user.getDepartmentId();
			if (departmentId == null) {
				unaffiliated++;
			} else if (scope.contains(departmentId)) {
				counts.merge(departmentId, 1, Integer::sum);
			}
		}
		final Map<Long, String> names = departmentRepository.findAllById(counts.keySet()).stream()
			.collect(Collectors.toMap(Department::getId, Department::getName));
		final List<DepartmentLoad> loads = new ArrayList<>();
		counts.entrySet().stream()
			.sorted(Map.Entry.comparingByKey())
			.forEach(entry -> loads.add(new DepartmentLoad(entry.getKey(), names.get(entry.getKey()), entry.getValue())));
		if (unaffiliated > 0) {
			loads.add(new DepartmentLoad(null, UNAFFILIATED_DEPARTMENT_NAME, unaffiliated));
		}
		return loads;
	}

	private Map<Long, User> usersById(final List<Long> ids) {
		return userRepository.findAllById(ids).stream()
			.collect(Collectors.toMap(User::getId, Function.identity()));
	}
}
