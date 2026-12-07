package org.wonik.coreviaai_be.domain.project.service.result;

import org.wonik.coreviaai_be.domain.project.entity.PhaseGateHistory;

public record PhaseGateHistoryResult(PhaseGateHistory history, String decidedByName) {
}
