package org.wonik.coreviaai_be.domain.ai.assistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;

/** 도구 결과 크기 제한. {@code @Tool} 콜백이 모델에 돌려주기 전에 적용한다. */
@Configuration
public class DataToolConfig {

	@Bean
	public ToolResultLimiter toolResultLimiter() {
		return new ToolResultLimiter(ToolResultLimiter.DEFAULT_MAX_CHARS);
	}
}
