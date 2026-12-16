package org.wonik.coreviaai_be.domain.assistant.tool.write.note;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.assistant.collector.ToolExecutionContext;

import tools.jackson.databind.json.JsonMapper;

class ProposeNoteDraftToolTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final ProposeNoteDraftTool tool = new ProposeNoteDraftTool();

	@Test
	@DisplayName("저장하지 않고 제안만 모은다. 두 번째 제안은 거절한다")
	void proposesOnce() {
		final ToolCallCollector collector = new ToolCallCollector();
		final ToolExecutionContext context = new ToolExecutionContext(7L, 3L, null, collector);

		final String first = tool.execute(context, jsonMapper.readTree("{\"title\":\"일정\",\"content\":\"월요일\"}"));
		final String second = tool.execute(context, jsonMapper.readTree("{\"title\":\"다른\",\"content\":\"본문\"}"));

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
		final ToolExecutionContext context = new ToolExecutionContext(7L, null, null, collector);

		final String result = tool.execute(context, jsonMapper.readTree("{\"title\":\"  \",\"content\":\"본문\"}"));

		assertThat(result).contains("INVALID_NOTE_DRAFT");
		assertThat(collector.pendingAction()).isNull();
	}
}
