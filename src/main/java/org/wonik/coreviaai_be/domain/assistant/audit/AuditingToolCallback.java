package org.wonik.coreviaai_be.domain.assistant.audit;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;
import org.wonik.coreviaai_be.domain.assistant.tool.AgentTool;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;

import tools.jackson.databind.JsonNode;

/**
 * 도구 실행 뒤 감사 로그를 남긴다. 인자·결과 원문은 남기지 않고 이름과 길이, 성공 여부만 남긴다.
 * 감사 로그는 짧은 별도 트랜잭션이라 도구 실행 동안 DB 연결을 잡지 않는다.
 */
@Component
public class AuditingToolCallback {

	private final AuditLogger auditLogger;
	private final TransactionTemplate transactionTemplate;

	public AuditingToolCallback(final AuditLogger auditLogger, final TransactionTemplate transactionTemplate) {
		this.auditLogger = auditLogger;
		this.transactionTemplate = transactionTemplate;
	}

	public String execute(
		final AuditActor actor,
		final AgentTool tool,
		final ToolExecutionContext context,
		final JsonNode arguments
	) {
		String outcome = "SUCCESS";
		int resultLength = 0;
		try {
			final String result = tool.execute(context, arguments);
			resultLength = result == null ? 0 : result.length();
			return result;
		} catch (RuntimeException exception) {
			outcome = "FAILED";
			throw exception;
		} finally {
			record(actor, tool.definition().name(), arguments == null ? 0 : arguments.toString().length(), resultLength, outcome);
		}
	}

	private void record(
		final AuditActor actor,
		final String toolName,
		final int argumentLength,
		final int resultLength,
		final String outcome
	) {
		final AuditChanges changes = AuditChanges.create()
			.value("tool", toolName)
			.value("argumentLength", argumentLength)
			.value("resultLength", resultLength)
			.value("outcome", outcome);
		transactionTemplate.executeWithoutResult(status -> auditLogger.record(
			actor, AuditAction.AI_ASSISTANT_TOOL_CALLED, AuditTargetType.USER, actor.userId(), changes));
	}
}
