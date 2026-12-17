package org.wonik.coreviaai_be.domain.management.risk.recalc;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 재계산 워커의 실행기 두 개.
 * - riskIoPool: DB에서 입력을 읽는 작업. 기다리는 시간이 많아 고정 16개로 둔다.
 * - riskCalcPool: 엔진 계산(순수 연산). CPU 코어 수만큼 둔다.
 * 두 풀을 섞으면 DB를 기다리는 스레드가 계산 스레드를 점유하므로 분리한다.
 */
@Configuration
public class RiskRecalcExecutorConfig {

	public static final int IO_THREADS = 16;

	@Bean(name = "riskIoPool", destroyMethod = "shutdown")
	@Qualifier("riskIoPool")
	public ExecutorService riskIoPool() {
		return newPool(IO_THREADS, "risk-io-");
	}

	@Bean(name = "riskCalcPool", destroyMethod = "shutdown")
	@Qualifier("riskCalcPool")
	public ExecutorService riskCalcPool() {
		return newPool(Runtime.getRuntime().availableProcessors(), "risk-calc-");
	}

	static ExecutorService newPool(final int threads, final String prefix) {
		final AtomicInteger seq = new AtomicInteger();
		return Executors.newFixedThreadPool(threads, runnable -> {
			final Thread thread = new Thread(runnable, prefix + seq.incrementAndGet());
			thread.setDaemon(true);
			return thread;
		});
	}
}
