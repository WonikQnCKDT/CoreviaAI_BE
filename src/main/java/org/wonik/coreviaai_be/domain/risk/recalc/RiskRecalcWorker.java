package org.wonik.coreviaai_be.domain.risk.recalc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.coreviaai_be.domain.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.risk.entity.RiskRecalcRequest;
import org.wonik.coreviaai_be.domain.risk.repository.RiskRecalcRequestRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * 재계산 대기 항목 한 건을 처리한다.
 * 잠금 → 입력 조립 → 엔진 계산 → 스냅샷·포인터 저장 → 대기 항목 삭제를 한 트랜잭션에서 한다.
 * 계산이나 저장이 실패하면 아무것도 남기지 않고, 대기 항목에는 실패 횟수만 따로 기록한다.
 */
@Service
@Slf4j
public class RiskRecalcWorker {

	/** 엔진 규칙 버전. 스냅샷마다 남겨 나중에 어떤 규칙으로 계산했는지 추적한다. */
	public static final String RULE_VERSION = "PDF01-1";

	/** 연속 실패가 이 횟수에 닿은 항목은 다시 입력이 바뀔 때까지 건너뛴다. */
	public static final int MAX_ATTEMPTS = 5;

	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

	private final RiskRecalcRequestRepository requestRepository;
	private final RiskInputLoader inputLoader;
	private final RiskSnapshotWriter snapshotWriter;
	private final TransactionTemplate workTx;
	private final TransactionTemplate failureTx;
	private final Clock clock;

	public RiskRecalcWorker(
		final RiskRecalcRequestRepository requestRepository,
		final RiskInputLoader inputLoader,
		final RiskSnapshotWriter snapshotWriter,
		final PlatformTransactionManager transactionManager,
		final Clock clock
	) {
		this.requestRepository = requestRepository;
		this.inputLoader = inputLoader;
		this.snapshotWriter = snapshotWriter;
		this.clock = clock;
		this.workTx = new TransactionTemplate(transactionManager);
		this.failureTx = new TransactionTemplate(transactionManager);
		this.failureTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/**
	 * @return 항목 하나를 처리했으면 true(성공이든 실패 기록이든), 처리할 항목이 없으면 false
	 */
	public boolean runOnce() {
		final AtomicReference<Claim> claimed = new AtomicReference<>();
		try {
			return Boolean.TRUE.equals(workTx.execute(status -> processClaimed(claimed)));
		} catch (final RuntimeException ex) {
			final Claim failed = claimed.get();
			if (failed != null) {
				failureTx.executeWithoutResult(status ->
					requestRepository.markFailed(failed.id(), clock.instant()));
				log.error("Risk recalc failed: requestId={}, projectId={}", failed.id(), failed.projectId(), ex);
			} else {
				log.error("Risk recalc aborted before claiming a request", ex);
			}
			return true;
		}
	}

	private boolean processClaimed(final AtomicReference<Claim> claimed) {
		final Optional<RiskRecalcRequest> next = requestRepository.lockNextClaimable(MAX_ATTEMPTS);
		if (next.isEmpty()) {
			return false;
		}
		final RiskRecalcRequest request = next.get();
		claimed.set(new Claim(request.getId(), request.getRequestedAt(), request.getProjectId()));

		final LocalDate baseDate = LocalDate.now(clock.withZone(BUSINESS_ZONE)).minusDays(1);
		final Optional<RiskInput> input = inputLoader.load(request.getProjectId(), baseDate);
		if (input.isPresent()) {
			final RiskResult result = RiskEngine.compute(input.get());
			snapshotWriter.save(result, RULE_VERSION, clock.instant());
		} else {
			log.info("Risk recalc skipped (no calculable input): projectId={}", request.getProjectId());
		}
		requestRepository.deleteClaimed(request.getId(), request.getRequestedAt());
		return true;
	}

	private record Claim(Long id, Instant requestedAt, Long projectId) {
	}
}
