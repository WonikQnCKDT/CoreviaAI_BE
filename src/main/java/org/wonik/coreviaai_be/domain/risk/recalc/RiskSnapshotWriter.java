package org.wonik.coreviaai_be.domain.risk.recalc;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.risk.engine.result.TaskRiskResult;
import org.wonik.coreviaai_be.domain.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.risk.entity.RiskPersonLoadResult;
import org.wonik.coreviaai_be.domain.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.risk.entity.RiskTaskResult;
import org.wonik.coreviaai_be.domain.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.risk.repository.RiskTaskResultRepository;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 엔진 결과를 스냅샷으로 저장하고 최신 포인터를 옮긴다.
 * 호출한 트랜잭션 안에서 실행되므로, 여기서 실패하면 스냅샷과 포인터가 함께 롤백된다.
 */
@Service
@RequiredArgsConstructor
public class RiskSnapshotWriter {

	private final RiskSnapshotRepository snapshotRepository;
	private final RiskTaskResultRepository taskResultRepository;
	private final RiskPersonLoadResultRepository personLoadResultRepository;
	private final ProjectRiskLatestRepository latestRepository;
	private final ObjectMapper objectMapper;

	public long save(final RiskResult result, final String ruleVersion, final Instant calculatedAt) {
		final var basis = result.scoreBasis();
		final RiskSnapshot snapshot = snapshotRepository.save(new RiskSnapshot(
			result.projectId(),
			result.baseDate(),
			calculatedAt,
			ruleVersion,
			result.projectPlannedEnd(),
			result.projectExpectedEnd(),
			result.projectDelayDays(),
			result.tasks().size(),
			basis == null ? null : basis.total().setScale(30, java.math.RoundingMode.HALF_UP),
			basis == null ? null : objectMapper.writeValueAsString(basis)));
		final Long snapshotId = snapshot.getId();

		taskResultRepository.saveAll(result.tasks().stream()
			.map(task -> toTaskEntity(snapshotId, task))
			.toList());
		personLoadResultRepository.saveAll(result.persons().stream()
			.map(person -> toPersonEntity(snapshotId, person))
			.toList());

		latestRepository.findById(result.projectId()).ifPresentOrElse(
			latest -> latest.moveTo(snapshotId, calculatedAt),
			() -> latestRepository.save(new ProjectRiskLatest(result.projectId(), snapshotId, calculatedAt)));
		return snapshotId;
	}

	private static RiskTaskResult toTaskEntity(final Long snapshotId, final TaskRiskResult task) {
		final var d = task.delay();
		final var i = task.impact();
		return new RiskTaskResult(
			snapshotId,
			task.taskId(),
			task.delayJudgment(),
			task.impactStatus(),
			d.d01(), d.d02(), d.d03(),
			d.d04(), d.d05(), d.d06(), d.d07(), d.d08(), d.d09(), d.d10(),
			d.zeroCapacity(), d.d11(),
			i.i01(), i.i02(), i.i03(), i.i06(), i.i07(),
			i.i05Inbound(), i.i12(), i.i14(), task.impactCause());
	}

	private static RiskPersonLoadResult toPersonEntity(final Long snapshotId, final PersonLoadResult person) {
		return new RiskPersonLoadResult(
			snapshotId,
			person.personId(),
			person.w01(),
			person.w02(),
			person.w03(),
			person.w04(),
			person.judgment());
	}
}
