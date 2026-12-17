package org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;

class ProposeNoteDraftToolTest {

	private final ProposeNoteDraftTool tool = new ProposeNoteDraftTool();

	@Test
	@DisplayName("저장하지 않고 제안만 모은다. 두 번째 제안은 거절한다")
	void proposesOnce() {
		final ToolCallCollector collector = new ToolCallCollector();
		final ToolContext context = context(collector);

		final String first = tool.proposeNoteDraft("일정", "월요일", null, context);
		final String second = tool.proposeNoteDraft("다른", "본문", null, context);

		assertThat(first).contains("PROPOSED");
		assertThat(second).contains("PENDING_ACTION_EXISTS");
		assertThat(collector.pendingAction().title()).isEqualTo("일정");
		assertThat(collector.pendingAction().type()).isEqualTo(AgentPendingAction.Type.SAVE_NOTE);
		assertThat(collector.pendingAction().projectId()).isNull();
	}

	@Test
	@DisplayName("제목이 없으면 제안을 만들지 않는다")
	void rejectsBlankTitle() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.proposeNoteDraft("  ", "본문", null, context(collector));

		assertThat(result).contains("INVALID_NOTE_DRAFT");
		assertThat(collector.pendingAction()).isNull();
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, 7L,
			ToolContextKeys.COLLECTOR, collector));
	}
}
