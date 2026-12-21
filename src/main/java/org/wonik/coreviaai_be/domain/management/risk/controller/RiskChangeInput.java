package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import org.wonik.coreviaai_be.domain.feature.wbs.entity.EffortHours;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** HTTP 입력만 변환한다. 저장된 시나리오와 엔진의 MD 값은 역변환하거나 반올림하지 않는다. */
public record RiskChangeInput(
	ChangeType type,
	Long taskId,
	Set<Long> assigneeIds,
	BigDecimal estimatedMd,
	LocalDate startDate,
	LocalDate endDate,
	Integer progressPercent,
	Set<Long> predecessorIds,
	String taskName,
	BigDecimal estimatedHours
) {
	Change toChange() {
		try {
			// 추천 SUPPORT 재실행의 0.75MD 등은 기존 정밀도를 유지하도록 엔진에서 직접 검증한다.
			if (estimatedMd != null && (estimatedHours != null || type != ChangeType.SUPPORT)) {
				throw new IllegalArgumentException("예상 시간만 입력해 주세요");
			}
			if (estimatedHours != null && type != ChangeType.ESTIMATED_MD
				&& type != ChangeType.ADD_TASK && type != ChangeType.SUPPORT) {
				throw new IllegalArgumentException("시간을 지정할 수 없는 변경 유형입니다");
			}
			final BigDecimal md = estimatedHours == null ? estimatedMd : EffortHours.toMd(estimatedHours);
			return new Change(type, taskId, assigneeIds, md, startDate, endDate, progressPercent, predecessorIds, taskName);
		} catch (IllegalArgumentException ex) {
			throw new CustomException(ErrorCode.INVALID_RISK_SIMULATION, ex);
		}
	}
}
