package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AssistantRouterTest {

	private final AssistantRouter router = new AssistantRouter();

	@Test
	void 요약이라는_낱말이_있으면_요약_요청이다() {
		assertThat(router.isSummaryRequest("현재 노트 요약해줘")).isTrue();
		assertThat(router.isSummaryRequest("요약")).isTrue();
	}

	@Test
	void 요약이_없는_질문은_지식_허브_질문이다() {
		assertThat(router.isSummaryRequest("배포 일정은 언제야?")).isFalse();
		assertThat(router.isSummaryRequest("핵심 규칙이 뭐야")).isFalse();
	}

	@Test
	void 비어_있거나_없는_질문은_요약_요청이_아니다() {
		assertThat(router.isSummaryRequest(null)).isFalse();
		assertThat(router.isSummaryRequest("   ")).isFalse();
	}
}
