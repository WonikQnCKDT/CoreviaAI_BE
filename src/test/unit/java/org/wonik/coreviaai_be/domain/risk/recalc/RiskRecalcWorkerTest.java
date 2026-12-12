package org.wonik.coreviaai_be.domain.risk.recalc;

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

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.wonik.coreviaai_be.domain.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.risk.entity.RiskRecalcRequest;
import org.wonik.coreviaai_be.domain.risk.repository.RiskRecalcRequestRepository;

/** 워커의 분기(없음·성공·입력 없음·실패)를 검증한다. 트랜잭션 매니저는 목으로 둔다. */
class RiskRecalcWorkerTest {

	private static final Instant REQUESTED_AT = Instant.parse("2026-12-10T00:01:00Z");
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T00:01:00Z"), ZoneOffset.UTC);

	private final RiskRecalcRequestRepository requestRepository = mock(RiskRecalcRequestRepository.class);
	private final RiskInputLoader inputLoader = mock(RiskInputLoader.class);
	private final RiskSnapshotWriter snapshotWriter = mock(RiskSnapshotWriter.class);
	private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);

	private RiskRecalcWorker worker() {
		return new RiskRecalcWorker(requestRepository, inputLoader, snapshotWriter, transactionManager, CLOCK);
	}

	private RiskRecalcRequest claim() {
		RiskRecalcRequest request = mock(RiskRecalcRequest.class);
		when(request.getId()).thenReturn(7L);
		when(request.getProjectId()).thenReturn(1L);
		when(request.getRequestedAt()).thenReturn(REQUESTED_AT);
		when(requestRepository.lockNextClaimable(RiskRecalcWorker.MAX_ATTEMPTS)).thenReturn(Optional.of(request));
		return request;
	}

	private static RiskInput oneTaskInput() {
		TaskInput task = new TaskInput(1L, 1L, 101L, LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-11"),
			new java.math.BigDecimal("5"), 20, false);
		return new RiskInput(1L, LocalDate.parse("2026-12-18"), LocalDate.parse("2026-12-09"),
			List.of(task), List.of(task), List.of(), List.of());
	}

	@Test
	void 처리할_항목이_없으면_false를_돌려주고_아무것도_하지_않는다() {
		when(requestRepository.lockNextClaimable(RiskRecalcWorker.MAX_ATTEMPTS)).thenReturn(Optional.empty());

		assertThat(worker().runOnce()).isFalse();
		verify(requestRepository, never()).deleteClaimed(any(), any());
		verify(snapshotWriter, never()).save(any(), any(), any());
	}

	@Test
	void 성공하면_전날_기준일로_계산해_저장하고_대기_항목을_지운다() {
		claim();
		when(inputLoader.load(1L, LocalDate.parse("2026-12-09"))).thenReturn(Optional.of(oneTaskInput()));

		assertThat(worker().runOnce()).isTrue();

		verify(snapshotWriter).save(any(), eq(RiskRecalcWorker.RULE_VERSION), eq(CLOCK.instant()));
		verify(requestRepository).deleteClaimed(7L, REQUESTED_AT);
		verify(requestRepository, never()).markFailed(any(), any());
	}

	@Test
	void 계산할_입력이_없으면_저장하지_않고_대기_항목만_지운다() {
		claim();
		when(inputLoader.load(eq(1L), any())).thenReturn(Optional.empty());

		assertThat(worker().runOnce()).isTrue();

		verify(snapshotWriter, never()).save(any(), any(), any());
		verify(requestRepository).deleteClaimed(7L, REQUESTED_AT);
	}

	@Test
	void 저장이_실패하면_대기_항목을_지우지_않고_실패_횟수만_기록한다() {
		claim();
		when(inputLoader.load(eq(1L), any())).thenReturn(Optional.of(oneTaskInput()));
		when(snapshotWriter.save(any(), any(), any())).thenThrow(new IllegalStateException("db down"));

		assertThat(worker().runOnce()).isTrue();

		verify(requestRepository, never()).deleteClaimed(any(), any());
		verify(requestRepository).markFailed(eq(7L), any());
	}
}
