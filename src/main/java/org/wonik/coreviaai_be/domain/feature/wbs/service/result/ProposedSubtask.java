package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.math.BigDecimal;

/**
 * 제안 하위작업.
 */
public record ProposedSubtask(String tempId, String name, String description, BigDecimal estimatedPersonDays) {
	public BigDecimal getEstimatedHours() {
		return org.wonik.coreviaai_be.domain.feature.wbs.entity.EffortHours.suggestedHours(estimatedPersonDays);
	}
}
