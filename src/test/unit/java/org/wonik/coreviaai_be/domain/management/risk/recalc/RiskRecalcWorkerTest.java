package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskRecalcRequest;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskRecalcRequestRepository;

/**
 * 워커의 분기(없음·성공·입력 없음·항목별 실패·배치 저장 실패)를 검증한다.
 * 트랜잭션 매니저는 목으로 둔다. 실행기는 실제 스레드 풀을 쓴다.
 */
class RiskRecalcWorkerTest {

	private static final Instant REQUESTED_AT = Instant.parse("2026-12-10T00:01:00Z");
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T00:01:00Z"), ZoneOffset.UTC);
	private static final int BATCH = 16;

	private final RiskRecalcRequestRepository requestRepository = mock(RiskRecalcRequestRepository.class);
	private final RiskInputLoader inputLoader = mock(RiskInputLoader.class);
	private final RiskSnapshotWriter snapshotWriter = mock(RiskSnapshotWriter.class);
	private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
	private ExecutorService ioPool;
	private ExecutorService calcPool;

	@BeforeEach
	void setUp() {
		ioPool = Executors.newFixedThreadPool(4);
		calcPool = Executors.newFixedThreadPool(2);
	}

	@AfterEach
	void tearDown() {
		ioPool.shutdownNow();
		calcPool.shutdownNow();
	}

	private RiskRecalcWorker worker() {
		return new RiskRecalcWorker(requestRepository, inputLoader, snapshotWriter, ioPool, calcPool,
			transactionManager, CLOCK);
	}

	private RiskRecalcRequest claim(final long id, final long projectId) {
		RiskRecalcRequest request = mock(RiskRecalcRequest.class);
		when(request.getId()).thenReturn(id);
		when(request.getProjectId()).thenReturn(projectId);
		when(request.getRequestedAt()).thenReturn(REQUESTED_AT);
		return request;
	}

	private void claimBatch(final RiskRecalcRequest... requests) {
		when(requestRepository.lockClaimableBatch(RiskRecalcWorker.MAX_ATTEMPTS, BATCH))
			.thenReturn(List.of(requests));
	}

	private static RiskInput oneTaskInput() {
		TaskInput task = new TaskInput(1L, 1L, 101L, LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-11"),
			new java.math.BigDecimal("5"), 20, false);
		return new RiskInput(1L, LocalDate.parse("2026-12-18"), LocalDate.parse("2026-12-09"),
			List.of(task), List.of(task), List.of(), List.of());
	}

	@Test
	void 처리할_항목이_없으면_0을_돌려주고_아무것도_하지_않는다() {
		claimBatch();

		assertThat(worker().runBatch(BATCH)).isZero();
		verify(requestRepository, never()).deleteClaimed(any(), any());
		verify(snapshotWriter, never()).saveAutomatic(any(), any(), any(), any());
	}

	@Test
	void 성공하면_전날_기준일로_계산해_저장하고_대기_항목을_지운다() {
		claimBatch(claim(7L, 1L));
		RiskInput original = oneTaskInput();
		when(inputLoader.load(1L, LocalDate.parse("2026-12-09"))).thenReturn(Optional.of(original));

		assertThat(worker().runBatch(BATCH)).isEqualTo(1);

		verify(snapshotWriter).saveAutomatic(eq(original), any(), eq(RiskRecalcWorker.RULE_VERSION), eq(CLOCK.instant()));
		verify(requestRepository).deleteClaimed(7L, REQUESTED_AT);
		verify(requestRepository, never()).markFailed(any(), any());
	}

	@Test
	void 계산할_입력이_없으면_저장하지_않고_대기_항목만_지운다() {
		claimBatch(claim(7L, 1L));
		when(inputLoader.load(eq(1L), any())).thenReturn(Optional.empty());

		assertThat(worker().runBatch(BATCH)).isEqualTo(1);

		verify(snapshotWriter, never()).saveAutomatic(any(), any(), any(), any());
		verify(requestRepository).deleteClaimed(7L, REQUESTED_AT);
	}

	@Test
	void 한_프로젝트의_입력_읽기가_실패해도_나머지_항목은_계속_처리한다() {
		claimBatch(claim(7L, 1L), claim(8L, 2L));
		when(inputLoader.load(eq(1L), any())).thenThrow(new IllegalStateException("db timeout"));
		when(inputLoader.load(eq(2L), any())).thenReturn(Optional.of(oneTaskInput()));

		assertThat(worker().runBatch(BATCH)).isEqualTo(2);

		verify(requestRepository).markFailed(eq(7L), any());
		verify(requestRepository, never()).deleteClaimed(eq(7L), any());
		verify(snapshotWriter).saveAutomatic(any(), any(), eq(RiskRecalcWorker.RULE_VERSION), eq(CLOCK.instant()));
		verify(requestRepository).deleteClaimed(8L, REQUESTED_AT);
	}

	@Test
	void 저장이_실패하면_배치를_롤백하는_예외가_나고_상위에서_실패를_기록한다() {
		claimBatch(claim(7L, 1L));
		when(inputLoader.load(eq(1L), any())).thenReturn(Optional.of(oneTaskInput()));
		when(snapshotWriter.saveAutomatic(any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));

		assertThat(worker().runBatch(BATCH)).isEqualTo(1);

		verify(requestRepository, never()).deleteClaimed(any(), any());
		verify(requestRepository).markFailed(eq(7L), any());
	}
}
