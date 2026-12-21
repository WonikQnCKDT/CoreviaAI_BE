package org.wonik.coreviaai_be.domain.feature.wbs.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/**
 * 작업·하위작업을 만들 때 받는 내용. 검증(기간·담당자·길이)이 끝난 값만 넘긴다.
 *
 * @param assigneeUserIds 담당자(프로젝트 멤버). 미지정이면 빈 집합
 * @param estimatedEffort 예상 공수(인일). 미입력이면 null
 */
public record TaskDetails(
	String name,
	String description,
	Set<Long> assigneeUserIds,
	LocalDate startDate,
	LocalDate endDate,
	BigDecimal estimatedEffort,
	BigDecimal estimatedHours
) {
	/** 기존 MD 기반 호출부 호환용. */
	public TaskDetails(
		String name,
		String description,
		Set<Long> assigneeUserIds,
		LocalDate startDate,
		LocalDate endDate,
		BigDecimal estimatedEffort
	) {
		this(name, description, assigneeUserIds, startDate, endDate, estimatedEffort, null);
	}

	public TaskDetails(final String name, final String description, final Long assigneeUserId,
		final LocalDate startDate, final LocalDate endDate, final BigDecimal estimatedEffort) {
		this(name, description, assigneeUserId == null ? Set.of() : Set.of(assigneeUserId), startDate, endDate, estimatedEffort);
	}

	public static TaskDetails fromHours(final String name, final String description, final Long assigneeUserId,
		final LocalDate startDate, final LocalDate endDate, final BigDecimal hours) {
		return new TaskDetails(name, description, assigneeUserId == null ? Set.of() : Set.of(assigneeUserId),
			startDate, endDate, null, hours);
	}

	public TaskDetails {
		if (estimatedHours != null) {
			if (estimatedEffort != null) {
				throw new IllegalArgumentException("estimatedHours and estimatedEffort are mutually exclusive");
			}
			estimatedHours = EffortHours.normalize(estimatedHours);
			estimatedEffort = EffortHours.toMd(estimatedHours);
		}
		assigneeUserIds = assigneeUserIds == null ? Set.of() : Set.copyOf(assigneeUserIds);
	}
}
