package org.wonik.coreviaai_be.domain.management.risk.engine.input;

import java.time.LocalDate;
import java.util.Objects;

/** PM이 확정한 점수 산정 기준. 현재 WBS와 독립된 불변 값이다. */
public record ApprovedPlan(int version, LocalDate plannedEnd, int taskCount, int assigneeCount,
        int milestoneCount) {

    public ApprovedPlan {
        Objects.requireNonNull(plannedEnd, "plannedEnd");
        if (version < 1 || taskCount < 1 || assigneeCount < 1 || milestoneCount < 0) {
            throw new IllegalArgumentException("Invalid approved risk plan");
        }
    }
}
