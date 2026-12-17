package org.wonik.coreviaai_be.domain.management.risk.engine.input;

import java.time.LocalDate;
import java.util.Set;

/** 마일스톤: 연결된 업무가 목표일까지 끝나야 한다. */
public record MilestoneInput(long id, LocalDate targetDate, Set<Long> taskIds) {

    public MilestoneInput {
        taskIds = Set.copyOf(taskIds);
    }
}
