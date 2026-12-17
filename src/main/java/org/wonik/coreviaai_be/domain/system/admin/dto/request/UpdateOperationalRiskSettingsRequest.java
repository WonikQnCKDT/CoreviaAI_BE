package org.wonik.coreviaai_be.domain.system.admin.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.AssertTrue;

public record UpdateOperationalRiskSettingsRequest(
	@Min(1) @Max(1000) int bottleneckWipThreshold,
	@Min(1) @Max(100) int workloadSharePercent,
	@Min(1) @Max(3650) int inactiveProjectDays,
	@Min(0) @Max(3650) int inactiveGraceDays,
	@NotBlank @Size(max = 200) String reason
) {
	@AssertTrue(message = "inactiveGraceDays must not exceed inactiveProjectDays")
	public boolean isGraceWithinInactiveWindow() { return inactiveGraceDays <= inactiveProjectDays; }
}
