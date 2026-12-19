package org.wonik.coreviaai_be.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class AssistantStreamAsyncRequestMatcherTest {

	private static final String STREAM_PATH = "/api/ai/assistant/stream";

	@Test
	void allowsOnlyPostAsyncRedispatchForAssistantStream() {
		final MockHttpServletRequest request = request(DispatcherType.ASYNC, "POST", STREAM_PATH);

		assertThat(CoreviaSecurityConfig.assistantStreamAsyncDispatchMatcher().matches(request)).isTrue();
	}

	@Test
	void doesNotAllowInitialRequestOrOtherAsyncPaths() {
		final var matcher = CoreviaSecurityConfig.assistantStreamAsyncDispatchMatcher();

		assertThat(matcher.matches(request(DispatcherType.REQUEST, "POST", STREAM_PATH))).isFalse();
		assertThat(matcher.matches(request(DispatcherType.ASYNC, "POST", "/api/admin/users"))).isFalse();
		assertThat(matcher.matches(request(DispatcherType.ASYNC, "GET", STREAM_PATH))).isFalse();
	}

	private static MockHttpServletRequest request(final DispatcherType dispatcherType, final String method, final String path) {
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.setDispatcherType(dispatcherType);
		request.setMethod(method);
		request.setServletPath(path);
		request.setRequestURI(path);
		return request;
	}
}
