package org.wonik.coreviaai_be.domain.management.risk.engine.input;

/** 선행 업무 → 후행 업무 관계(완료 후 시작, FINISH_TO_START). */
public record DependencyInput(long predecessorId, long successorId) {
}
