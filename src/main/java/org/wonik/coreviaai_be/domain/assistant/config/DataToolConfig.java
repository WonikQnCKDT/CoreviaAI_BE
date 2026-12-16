package org.wonik.coreviaai_be.domain.assistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;

/** 도구 결과 크기 제한을 Agent 루프에 연결한다. 도구 목록은 {@code DataToolRegistry}가 모은다. */
@Configuration
public class DataToolConfig {

	@Bean
	public ToolResultLimiter toolResultLimiter() {
		return new ToolResultLimiter(ToolResultLimiter.DEFAULT_MAX_CHARS);
	}
}
