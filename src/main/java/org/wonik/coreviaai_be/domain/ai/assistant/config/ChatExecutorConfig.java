package org.wonik.coreviaai_be.domain.ai.assistant.config;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 챗봇 비동기 요청 처리 전용 실행기 설정. */
@Configuration
public class ChatExecutorConfig {

    @Bean(name = "chatExecutor", destroyMethod = "shutdown")
    @Qualifier("chatExecutor")
    public ExecutorService chatExecutor(
            @Value("${app.ai.chat.worker-threads:2}")
            final int workerThreads,

            @Value("${app.ai.chat.queue-capacity:4}")
            final int queueCapacity
    ) {

        if (workerThreads <= 0 || queueCapacity <= 0) {
            throw new IllegalArgumentException(
                    "Invalid chat executor configuration"
            );
        }

        final AtomicInteger sequence = new AtomicInteger();

        return new ThreadPoolExecutor(
                workerThreads,
                workerThreads,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),

                runnable -> {
                    final Thread thread = new Thread(
                            runnable,
                            "chat-worker-" + sequence.incrementAndGet()
                    );

                    thread.setDaemon(true);

                    return thread;
                },

                new ThreadPoolExecutor.AbortPolicy()
        );
    }
}