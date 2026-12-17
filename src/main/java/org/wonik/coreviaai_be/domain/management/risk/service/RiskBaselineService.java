package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskBaseline;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcQueue;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskBaselineRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

@Service
@RequiredArgsConstructor
public class RiskBaselineService {

    private final ProjectAccessPolicy accessPolicy;
    private final ProjectFeatureAssignmentRepository features;
    private final RiskBaselineRepository baselineRepository;
    private final RiskInputLoader inputLoader;
    private final RiskRecalcQueue recalcQueue;
    private final Clock clock;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public BaselineView find(final Long viewerId, final Long projectId) {
        accessPolicy.getVisibleProject(viewerId, projectId);
        if (!accessPolicy.isPm(viewerId, projectId)) {
            throw new CustomException(ErrorCode.PROJECT_PM_ONLY);
        }
        requireWbs(projectId);
        return baselineRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .map(BaselineView::from).orElseGet(BaselineView::unapproved);
    }

    @Transactional
    public BaselineView approve(final Long viewerId, final Long projectId, final int expectedVersion) {
        accessPolicy.getManagedProject(viewerId, projectId);
        requireWbs(projectId);
        // WBS 변경 및 worker와 동일한 대기열 잠금 순서. 실패 시 요청도 함께 롤백된다.
        recalcQueue.enqueueInputChanged(projectId);
        final var project = accessPolicy.getManagedProjectForUpdate(viewerId, projectId);
        // 최초 권한 조회에서 영속성 컨텍스트에 적재된 프로젝트의 최신 값을 다시 읽는다.
        entityManager.refresh(project);
        accessPolicy.requireWritable(project);
        requireWbs(projectId);
        int currentVersion = baselineRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .map(RiskBaseline::getVersion).orElse(0);
        if (currentVersion != expectedVersion) {
            throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        if (project.getEndDate() == null) {
            throw incomplete();
        }
        LocalDate baseDate = LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul"))).minusDays(1);
        final var input = inputLoader.load(projectId, baseDate).orElseThrow(RiskBaselineService::incomplete);
        int taskCount = input.projectTasks().size();
        int assigneeCount = (int) input.projectTasks().stream()
                .flatMap(t -> t.assigneeIds().stream()).distinct().count();
        if (taskCount == 0 || assigneeCount == 0) {
            throw incomplete();
        }
        final var plan = new ApprovedPlan(currentVersion + 1, project.getEndDate(), taskCount,
                assigneeCount, input.milestones().size());
        return BaselineView.from(baselineRepository.save(
                new RiskBaseline(projectId, plan, viewerId, clock.instant())));
    }

    private void requireWbs(final Long projectId) {
        if (!features.existsByProjectIdAndFeature(projectId, ProjectFeature.WBS)) {
            throw new CustomException(ErrorCode.FEATURE_DISABLED);
        }
    }

    private static CustomException incomplete() {
        return new CustomException(ErrorCode.RISK_BASELINE_INCOMPLETE);
    }

    public record BaselineView(int version, LocalDate plannedEnd, Integer taskCount, Integer assigneeCount,
            Integer milestoneCount, Long approvedBy, Instant approvedAt) {

        static BaselineView from(final RiskBaseline baseline) {
            return new BaselineView(baseline.getVersion(), baseline.getPlannedEnd(), baseline.getTaskCount(),
                    baseline.getAssigneeCount(), baseline.getMilestoneCount(), baseline.getApprovedBy(),
                    baseline.getApprovedAt());
        }

        static BaselineView unapproved() {
            return new BaselineView(0, null, null, null, null, null, null);
        }
    }
}
