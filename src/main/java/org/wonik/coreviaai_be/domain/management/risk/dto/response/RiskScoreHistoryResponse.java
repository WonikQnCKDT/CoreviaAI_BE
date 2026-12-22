package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record RiskScoreHistoryResponse(List<Item> items, String nextCursor, boolean hasNext) {

	public record Item(Long snapshotId, LocalDate baseDate, Instant calculatedAt, Integer riskScore,
		String planVersion, String scoreVersion, String ruleVersion, Long analysisVersion) {

        public Item(Long snapshotId, LocalDate baseDate,
                Instant calculatedAt, Integer riskScore,
                String planVersion, String scoreVersion,
                String ruleVersion) {
            this(snapshotId, baseDate, calculatedAt,
                    riskScore, planVersion, scoreVersion,
                    ruleVersion, null);
        }
	}
}
