package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskDetection;

/** Latest successful project delay detections (FR-AIR-01, consumed by FR-DSH-01). */
public record RiskDetectionListResponse(LocalDate runDate, List<Item> items) {

	public record Item(
		Long id,
		String reasonCode,
		String targetType,
		Long targetId,
		String targetName,
		BigDecimal metricValue,
		Integer impactDays
	) {
		public static Item of(final RiskDetection detection, final String targetName) {
			return new Item(detection.getId(), detection.getReasonCode().name(), detection.getTargetType().name(),
				detection.getTargetId(), targetName, detection.getMetricValue(), detection.getImpactDays());
		}
	}
}
