package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskReasonCode;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskTargetType;
import org.wonik.coreviaai_be.domain.management.risk.policy.BottleneckWipPolicy;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.service.result.DetectedRisk;

import lombok.RequiredArgsConstructor;

/**
 * 한 프로젝트의 업무 과부하 감지(FR-AIR-02 · SCRUM-136). 판정은 {@link RiskEngine}의 W01~W07을 그대로 쓴다.
 * 기준일 다음 영업일부터 5영업일 동안 담당자가 맡은 모든 프로젝트의 잔여 공수를 가용량(하루 1MD)과 비교하며,
 * W03(공수 초과량) > 0이면 과부하 위험이다. 스냅샷 계산({@code RiskRecalcWorker})과 같은 식을 쓴다.
 */
@Service
@RequiredArgsConstructor
public class OverloadDetectionService {

	private final RiskInputLoader riskInputLoader;
	private final WbsTaskRepository taskRepository;

	public List<DetectedRisk> detectForProject(final Long projectId, final LocalDate baseDate) {
		return riskInputLoader.load(projectId, baseDate)
			.map(RiskEngine::compute)
			.map(result -> overloaded(projectId, result))
			.orElse(List.of());
	}

	public List<DetectedRisk> detectBottlenecks(final Long projectId, final int wipThreshold) {
		final List<WbsTask> tasks = taskRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId);
		return BottleneckWipPolicy.evaluate(tasks.stream().map(task -> new BottleneckWipPolicy.Task(
			task.getId(), task.getAssigneeUserIds(), task.getParentTaskId(), task.getStatus())).toList(), wipThreshold)
			.stream().map(hit -> new DetectedRisk(projectId, RiskReasonCode.STATUS_STAY,
				RiskTargetType.USER, hit.assigneeId(), BigDecimal.valueOf(hit.count()),
				"{\"wipCount\":" + hit.count() + ",\"threshold\":" + wipThreshold + "}"))
			.toList();
	}

	static List<DetectedRisk> overloaded(final Long projectId, final RiskResult result) {
		return result.persons().stream()
			.filter(person -> person.judgment() == OverloadJudge.Judgment.OVERLOAD_RISK)
			.map(person -> new DetectedRisk(
				projectId,
				RiskReasonCode.OVER_ALLOCATION,
				RiskTargetType.USER,
				person.personId(),
				person.w04(),
				detailsJson(person)))
			.toList();
	}

	private static String detailsJson(final PersonLoadResult person) {
		return "{\"w01\":" + plain(person.w01())
			+ ",\"w02\":" + plain(person.w02())
			+ ",\"w03\":" + plain(person.w03())
			+ ",\"w04\":" + plain(person.w04())
			+ ",\"rule\":\"W03>0\"}";
	}

	private static String plain(final BigDecimal value) {
		return value == null ? "null" : value.toPlainString();
	}
}
