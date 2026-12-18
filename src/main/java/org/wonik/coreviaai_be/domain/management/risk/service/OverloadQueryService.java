package org.wonik.coreviaai_be.domain.management.risk.service;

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
 * 프로젝트의 최신 스냅샷에서 업무 과부하 결과를 조회한다.
 *
 * 일반 사내 사용자는 프로젝트 공개 범위에 따라
 * 개인별 과부하 정보를 조회할 수 있다.
 *
 * 경영진의 부서별 집계 조회 제한은 유지한다.
 * 과부하 판정 기준 및 기존 계산 결과는 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class OverloadQueryService {

    static final String UNAFFILIATED_DEPARTMENT_NAME =
            "소속 없음";

    static final int THRESHOLD_PERCENT = 100;

    private final ProjectAccessPolicy accessPolicy;
    private final ProjectVisibilityPolicy visibilityPolicy;

    private final ProjectRiskLatestRepository latestRepository;
    private final RiskSnapshotRepository snapshotRepository;
    private final RiskPersonLoadResultRepository personLoadRepository;

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;

    @Transactional(readOnly = true)
    public OverloadView find(
            final Long viewerId,
            final Long projectId) {

        // 프로젝트 공개 범위 검증
        accessPolicy.getVisibleProject(
                viewerId,
                projectId);

        final User viewer =
                accessPolicy.getViewer(viewerId);

        final Scope scope =
                resolveScope(
                        viewer,
                        viewerId,
                        projectId);

        final Optional<ProjectRiskLatest> latest =
                latestRepository.findById(projectId);

        if (latest.isEmpty()) {

            return OverloadView.empty(
                    scope,
                    THRESHOLD_PERCENT);
        }

        final var snapshot =
                snapshotRepository.findById(
                        latest.get().getSnapshotId())
                        .orElseThrow();

        final List<RiskPersonLoadResult> overloaded =
                personLoadRepository
                        .findAllBySnapshotIdOrderByPersonIdAsc(
                                snapshot.getId())

                        .stream()

                        .filter(row ->
                                row.getJudgment()
                                        == OverloadJudge.Judgment.OVERLOAD_RISK)

                        .toList();

        if (scope == Scope.DEPARTMENTS) {

            return new OverloadView(
                    scope,
                    THRESHOLD_PERCENT,
                    snapshot.getBaseDate(),
                    List.of(),

                    departmentsOf(
                            viewer,
                            overloaded.stream()
                                    .map(RiskPersonLoadResult::getPersonId)
                                    .toList()));
        }

        return new OverloadView(
                scope,
                THRESHOLD_PERCENT,
                snapshot.getBaseDate(),
                assigneesOf(overloaded),
                List.of());
    }

    /**
     * 업무 과부하 조회 범위 판정.
     *
     * 일반 사내 사용자는 PM 여부와 관계없이
     * 프로젝트 공개 범위에 따라 조회한다.
     *
     * 호출자는 프로젝트 가시성을 먼저 검증한다.
     */
    Scope resolveScope(
            final User viewer,
            final Long viewerId,
            final Long projectId) {

        // 기존 외부 계정 제한 유지
        if (viewer.isExternal()) {

            throw new CustomException(
                    ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
        }

        // 기존 경영진의 부서별 집계 조회 유지
        if (viewer.getSystemRole()
                == SystemRole.EXECUTIVE) {

            return Scope.DEPARTMENTS;
        }

        // 기존 시스템 관리자 처리 유지
        if (viewer.getSystemRole()
                == SystemRole.SYSTEM_ADMIN) {

            return Scope.ASSIGNEES;
        }

        // 프로젝트 공개 범위 기반 상세 조회
        if (accessPolicy.canViewRiskDetails(
                viewerId,
                projectId)) {

            return Scope.ASSIGNEES;
        }

        throw new CustomException(
                ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
    }

    /**
     * 담당자별 업무 과부하 응답 구성.
     */
    private List<AssigneeLoad> assigneesOf(
            final List<RiskPersonLoadResult> rows) {

        if (rows.isEmpty()) {
            return List.of();
        }

        final Map<Long, User> users =
                usersById(
                        rows.stream()
                                .map(RiskPersonLoadResult::getPersonId)
                                .toList());

        final List<AssigneeLoad> loads =
                new ArrayList<>();

        for (final RiskPersonLoadResult row : rows) {

            final User user =
                    users.get(row.getPersonId());

            // 기존 가용 공수 0인 경우의
            // 부하율 표시 정책 유지
            if (user == null || row.getW04() == null) {
                continue;
            }

            loads.add(
                    new AssigneeLoad(
                            user.getId(),
                            user.getName(),
                            row.getW04(),
                            row.getW01(),
                            row.getW02().intValue()));
        }

        loads.sort(
                Comparator.comparing(
                        AssigneeLoad::userId));

        return loads;
    }

    /**
     * 경영진의 소속 범위 내 부서별
     * 과부하 인원 집계를 반환한다.
     */
    List<DepartmentLoad> departmentsOf(
            final User executive,
            final List<Long> overloadedIds) {

        if (overloadedIds.isEmpty()) {
            return List.of();
        }

        final Set<Long> scope =
                visibilityPolicy.executiveScope(
                        executive.getDepartmentId());

        final Map<Long, User> users =
                usersById(overloadedIds);

        final Map<Long, Integer> counts =
                new HashMap<>();

        int unaffiliated = 0;

        for (final Long personId : overloadedIds) {

            final User user =
                    users.get(personId);

            if (user == null) {
                continue;
            }

            final Long departmentId =
                    user.getDepartmentId();

            if (departmentId == null) {

                unaffiliated++;

            } else if (scope.contains(departmentId)) {

                counts.merge(
                        departmentId,
                        1,
                        Integer::sum);
            }
        }

        final Map<Long, String> names =
                departmentRepository
                        .findAllById(counts.keySet())

                        .stream()

                        .collect(
                                Collectors.toMap(
                                        Department::getId,
                                        Department::getName));

        final List<DepartmentLoad> loads =
                new ArrayList<>();

        counts.entrySet()
                .stream()

                .sorted(
                        Map.Entry.comparingByKey())

                .forEach(entry ->

                        loads.add(
                                new DepartmentLoad(
                                        entry.getKey(),
                                        names.get(entry.getKey()),
                                        entry.getValue())));

        if (unaffiliated > 0) {

            loads.add(
                    new DepartmentLoad(
                            null,
                            UNAFFILIATED_DEPARTMENT_NAME,
                            unaffiliated));
        }

        return loads;
    }

    /**
     * 담당자 정보 일괄 조회.
     */
    Map<Long, User> usersById(
            final List<Long> ids) {

        return userRepository
                .findAllById(ids)

                .stream()

                .collect(
                        Collectors.toMap(
                                User::getId,
                                Function.identity()));
    }
}