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
	BigDecimal estimatedEffort
) {
	public TaskDetails(final String name, final String description, final Long assigneeUserId,
		final LocalDate startDate, final LocalDate endDate, final BigDecimal estimatedEffort) {
		this(name, description, assigneeUserId == null ? Set.of() : Set.of(assigneeUserId), startDate, endDate, estimatedEffort);
	}

	public TaskDetails {
		assigneeUserIds = assigneeUserIds == null ? Set.of() : Set.copyOf(assigneeUserIds);
	}
}
