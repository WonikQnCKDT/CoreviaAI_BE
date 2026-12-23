package org.wonik.coreviaai_be.domain.management.risk.recalc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskRecalcRequest;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskRecalcRequestRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * 재계산 대기 항목을 배치 단위로 처리한다.
 * <ol>
 *   <li>메인 트랜잭션에서 항목을 잠근다(FOR UPDATE SKIP LOCKED).</li>
 *   <li>입력 읽기는 riskIoPool에서 병렬로 한다.</li>
 *   <li>엔진 계산은 riskCalcPool에서 병렬로 한다.</li>
 *   <li>스냅샷 저장과 대기 항목 삭제는 메인 스레드에서 같은 트랜잭션으로 한다.
 *       잠금을 잡은 트랜잭션이 다른 스레드에 걸쳐 있을 수 없기 때문이다.</li>
 * </ol>
 * 항목 하나의 입력 읽기나 계산이 실패하면 그 항목에만 실패 횟수를 남긴다.
 * 저장이 실패하면 배치 전체를 롤백하고, 배치의 모든 항목에 실패 횟수를 남긴다.
 */
@Service
@Slf4j
public class RiskRecalcWorker {

	/** 엔진 규칙 버전. 스냅샷마다 남겨 나중에 어떤 규칙으로 계산했는지 추적한다. */
	public static final String RULE_VERSION = "PDF01-3";

	/** 연속 실패가 이 횟수에 닿은 항목은 다시 입력이 바뀔 때까지 건너뛴다. */
	public static final int MAX_ATTEMPTS = 5;

	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

	private final RiskRecalcRequestRepository requestRepository;
	private final RiskInputLoader inputLoader;
	private final RiskSnapshotWriter snapshotWriter;
	private final ExecutorService ioPool;
	private final ExecutorService calcPool;
	private final TransactionTemplate workTx;
	private final TransactionTemplate failureTx;
	private final Clock clock;

	public RiskRecalcWorker(
		final RiskRecalcRequestRepository requestRepository,
		final RiskInputLoader inputLoader,
		final RiskSnapshotWriter snapshotWriter,
		@Qualifier("riskIoPool") final ExecutorService ioPool,
		@Qualifier("riskCalcPool") final ExecutorService calcPool,
		final PlatformTransactionManager transactionManager,
		final Clock clock
	) {
		this.requestRepository = requestRepository;
		this.inputLoader = inputLoader;
		this.snapshotWriter = snapshotWriter;
		this.ioPool = ioPool;
		this.calcPool = calcPool;
		this.clock = clock;
		this.workTx = new TransactionTemplate(transactionManager);
		this.failureTx = new TransactionTemplate(transactionManager);
		this.failureTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/**
	 * @param batchSize 한 번에 잠글 최대 항목 수
	 * @return 이번 배치에서 잠근 항목 수(성공·실패 기록 모두 포함). 0이면 처리할 항목이 없다.
	 */
	public int runBatch(final int batchSize) {
		final List<Claim> claimed = new ArrayList<>();
		try {
			final Integer count = workTx.execute(status -> processBatch(batchSize, claimed));
			return count == null ? 0 : count;
		} catch (final RuntimeException ex) {
			for (final Claim claim : claimed) {
				failureTx.executeWithoutResult(status ->
					requestRepository.markFailed(claim.id(), clock.instant()));
			}
			log.error("Risk recalc batch rolled back: claimed={}", claimed.size(), ex);
			return claimed.size();
		}
	}

	private int processBatch(final int batchSize, final List<Claim> claimed) {
		final List<RiskRecalcRequest> locked = requestRepository.lockClaimableBatch(MAX_ATTEMPTS, batchSize);
		if (locked.isEmpty()) {
			return 0;
		}
		for (final RiskRecalcRequest request : locked) {
			claimed.add(new Claim(request.getId(), request.getRequestedAt(), request.getProjectId()));
		}

		final LocalDate baseDate = LocalDate.now(clock.withZone(BUSINESS_ZONE)).minusDays(1);
		final List<Outcome> outcomes = compute(claimed, baseDate);

		final Instant now = clock.instant();
		for (final Outcome outcome : outcomes) {
			final Claim claim = outcome.claim();
			if (outcome.failure() != null) {
				requestRepository.markFailed(claim.id(), now);
				log.error("Risk recalc failed: requestId={}, projectId={}", claim.id(), claim.projectId(),
					outcome.failure());
				continue;
			}
			if (outcome.result() != null) {
				snapshotWriter.saveAutomatic(outcome.input(), outcome.result(), RULE_VERSION, now);
			} else {
				log.info("Risk recalc skipped (no calculable input): projectId={}", claim.projectId());
			}
			requestRepository.deleteClaimed(claim.id(), claim.requestedAt());
		}
		return locked.size();
	}

	/** 입력 읽기(ioPool) → 계산(calcPool) 순서로 실행하고 항목별 결과를 모은다. */
	private List<Outcome> compute(final List<Claim> claims, final LocalDate baseDate) {
		final List<Future<Optional<RiskInput>>> loads = new ArrayList<>();
		for (final Claim claim : claims) {
			loads.add(ioPool.submit(() -> inputLoader.load(claim.projectId(), baseDate)));
		}

		final List<Outcome> outcomes = new ArrayList<>();
		final List<Future<RiskResult>> computes = new ArrayList<>();
		final List<Integer> computeIndex = new ArrayList<>();
		final Outcome[] slots = new Outcome[claims.size()];
		final RiskInput[] inputs = new RiskInput[claims.size()];
		for (int i = 0; i < claims.size(); i++) {
			try {
				final Optional<RiskInput> input = await(loads.get(i));
				if (input.isEmpty()) {
					slots[i] = new Outcome(claims.get(i), null, null, null);
					continue;
				}
				final RiskInput ready = input.get();
				inputs[i] = ready;
				computes.add(calcPool.submit(() -> RiskEngine.compute(ready)));
				computeIndex.add(i);
			} catch (final RuntimeException ex) {
				slots[i] = new Outcome(claims.get(i), null, null, ex);
			}
		}
		for (int k = 0; k < computes.size(); k++) {
			final int i = computeIndex.get(k);
			try {
				slots[i] = new Outcome(claims.get(i), inputs[i], await(computes.get(k)), null);
			} catch (final RuntimeException ex) {
				slots[i] = new Outcome(claims.get(i), null, null, ex);
			}
		}
		for (final Outcome outcome : slots) {
			outcomes.add(outcome);
		}
		return outcomes;
	}

	private static <T> T await(final Future<T> future) {
		try {
			return future.get();
		} catch (final InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Risk recalc interrupted", ex);
		} catch (final ExecutionException ex) {
			final Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtime) {
				throw runtime;
			}
			throw new IllegalStateException("Risk recalc task failed", cause);
		}
	}

	private record Claim(Long id, Instant requestedAt, Long projectId) {
	}

	/** 항목 하나의 처리 결과. result와 failure는 동시에 채워지지 않는다. 둘 다 null이면 계산할 입력이 없다. */
	private record Outcome(Claim claim, RiskInput input, RiskResult result, RuntimeException failure) {
	}
}
