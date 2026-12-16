package org.wonik.coreviaai_be.domain.ai.assistant.audit;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.global.audit.AuditActor;

/**
 * {@code @Tool} 실행 앞뒤에서 질문자, 반복 호출, 결과 길이, 감사 로그만 본다.
 * 인자 원문은 로그에 남기지 않고, 사용자 ID는 도구 인자에서 읽지 않는다.
 */
public final class GuardedToolCallback implements ToolCallback {

	static final int MAX_ARGUMENT_CHARS = 8000;

	private final ToolCallback delegate;
	private final ToolResultLimiter limiter;
	private final AuditingToolCallback auditing;

	public GuardedToolCallback(
		final ToolCallback delegate,
		final ToolResultLimiter limiter,
		final AuditingToolCallback auditing
	) {
		this.delegate = delegate;
		this.limiter = limiter;
		this.auditing = auditing;
	}

	@Override
	public ToolDefinition getToolDefinition() {
		return delegate.getToolDefinition();
	}

	@Override
	public ToolMetadata getToolMetadata() {
		return delegate.getToolMetadata();
	}

	@Override
	public String call(final String toolInput) {
		return ToolResponses.error("UNAUTHORIZED");
	}

	@Override
	public String call(final String toolInput, final ToolContext toolContext) {
		final AuditActor actor = actor(toolContext);
		if (actor == null || actor.userId() == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final String arguments = toolInput == null ? "{}" : toolInput;
		if (arguments.length() > MAX_ARGUMENT_CHARS) {
			return ToolResponses.error("ARGUMENTS_TOO_LARGE");
		}
		final String name = getToolDefinition().name();
		if (!seenCalls(toolContext).add(name + "\n" + arguments)) {
			return ToolResponses.error("REPEATED_TOOL_CALL");
		}
		notifyProgress(toolContext, name);
		return auditing.execute(actor, name, arguments.length(), () -> limiter.limit(delegate.call(arguments, toolContext)));
	}

	private static AuditActor actor(final ToolContext toolContext) {
		if (toolContext == null) {
			return null;
		}
		final Object value = toolContext.getContext().get(ToolContextKeys.ACTOR);
		return value instanceof AuditActor actor ? actor : null;
	}

	@SuppressWarnings("unchecked")
	private static Set<String> seenCalls(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.SEEN_CALLS);
		if (value instanceof Set<?> set) {
			return (Set<String>) set;
		}
		return new HashSet<>();
	}

	@SuppressWarnings("unchecked")
	private static void notifyProgress(final ToolContext toolContext, final String name) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROGRESS);
		if (!(value instanceof Consumer<?> consumer)) {
			return;
		}
		try {
			((Consumer<String>) consumer).accept(name);
		} catch (RuntimeException ignored) {
			// 진행 알림 실패가 도구 실행을 막지 않는다.
		}
	}
}
