package org.wonik.coreviaai_be.domain.feature.wbs.drafttoken;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI WBS 초안 설정(app.wbs.ai-draft.*).
 *
 * @param tokenTtl    초안을 반영할 수 있는 시간. PM이 검토하는 동안 만료되지 않을 만큼 둔다
 * @param tokenStore  토큰 저장소 종류(redis | memory). memory는 테스트 전용
 * @param reuseWindow 같은 요청이 다시 왔을 때 저장된 초안을 돌려주는 기간. 지나면 AI를 다시 부른다. 생략하면 10분
 */
@ConfigurationProperties(prefix = "app.wbs.ai-draft")
public record WbsAiDraftProperties(Duration tokenTtl, String tokenStore, Duration reuseWindow) {

	static final Duration DEFAULT_REUSE_WINDOW = Duration.ofMinutes(10);

	public WbsAiDraftProperties {
		if (reuseWindow == null) {
			reuseWindow = DEFAULT_REUSE_WINDOW;
		}
	}
}
