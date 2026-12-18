package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;

/** PM이 명시적으로 확정한 위험 점수 비교 기준. 갱신 대신 새 버전을 추가한다. */
@Getter
@Entity
@Table(name = "risk_baseline")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskBaseline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Column(name = "version", nullable = false, updatable = false)
    private int version;

    @Column(name = "planned_end", nullable = false, updatable = false)
    private LocalDate plannedEnd;

    @Column(name = "task_count", nullable = false, updatable = false)
    private int taskCount;

    @Column(name = "assignee_count", nullable = false, updatable = false)
    private int assigneeCount;

    @Column(name = "milestone_count", nullable = false, updatable = false)
    private int milestoneCount;

    @Column(name = "approved_by", nullable = false, updatable = false)
    private Long approvedBy;

    @Column(name = "approved_at", nullable = false, updatable = false)
    private Instant approvedAt;

    public RiskBaseline(final Long projectId, final ApprovedPlan plan, final Long approvedBy,
            final Instant approvedAt) {
        this.projectId = projectId;
        this.version = plan.version();
        this.plannedEnd = plan.plannedEnd();
        this.taskCount = plan.taskCount();
        this.assigneeCount = plan.assigneeCount();
        this.milestoneCount = plan.milestoneCount();
        this.approvedBy = approvedBy;
        this.approvedAt = approvedAt;
    }

    public ApprovedPlan toApprovedPlan() {
        return new ApprovedPlan(version, plannedEnd, taskCount, assigneeCount, milestoneCount);
    }
}
