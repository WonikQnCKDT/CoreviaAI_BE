package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 예상 시간 원본을 저장하고, 8시간=1MD 기준으로 한 번만 올림한다. */
public final class EffortHours {

	public static final BigDecimal MAX_HOURS = new BigDecimal("799999.2");
	private static final BigDecimal HOURS_PER_MD = BigDecimal.valueOf(8);

	private EffortHours() {
	}

	public static BigDecimal normalize(final BigDecimal hours) {
		if (hours.signum() <= 0 || hours.compareTo(MAX_HOURS) > 0 || hours.stripTrailingZeros().scale() > 30) {
			throw new IllegalArgumentException("Invalid estimated hours");
		}
		return hours.stripTrailingZeros();
	}

	public static BigDecimal toMd(final BigDecimal hours) {
		return normalize(hours).divide(HOURS_PER_MD, 1, RoundingMode.CEILING);
	}
}
