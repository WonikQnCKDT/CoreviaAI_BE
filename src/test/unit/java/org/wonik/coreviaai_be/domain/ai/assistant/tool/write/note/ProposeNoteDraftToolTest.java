package org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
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

	@Test
	@DisplayName("폴더가 없으면 개인 노트 수신함이라고 알려 준다")
	void tellsInboxWhenNoFolder() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.proposeNoteDraft("일정", "월요일", null, context(collector));

		assertThat(result).contains("개인 노트 · 수신함");
		assertThat(collector.pendingAction().folderId()).isNull();
		assertThat(collector.pendingAction().projectId()).isNull();
	}

	@Test
	@DisplayName("폴더가 있으면 선택한 폴더라고 알려 주고 폴더를 담는다")
	void tellsSelectedFolder() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.proposeNoteDraft("일정", "월요일", 9L, context(collector));

		assertThat(result).contains("개인 노트 · 선택한 폴더");
		assertThat(collector.pendingAction().folderId()).isEqualTo(9L);
	}

	@Test
	@DisplayName("폴더 번호가 0이면 폴더를 정하지 않은 것으로 보고 수신함에 저장한다. 음수는 거절한다")
	void treatsZeroFolderAsInbox() {
		final ToolCallCollector zero = new ToolCallCollector();
		final ToolCallCollector negative = new ToolCallCollector();

		final String zeroResult = tool.proposeNoteDraft("일정", "월요일", 0L, context(zero));
		final String negativeResult = tool.proposeNoteDraft("일정", "월요일", -1L, context(negative));

		assertThat(zeroResult).contains("PROPOSED").contains("개인 노트 · 수신함");
		assertThat(zero.pendingAction().folderId()).isNull();
		assertThat(negativeResult).contains("INVALID_NOTE_DRAFT");
		assertThat(negative.pendingAction()).isNull();
	}

	@Test
	@DisplayName("출처가 없으면 본문을 그대로 둔다")
	void keepsContentWithoutSources() {
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.proposeNoteDraft("일정", "월요일", null, context(collector));

		assertThat(collector.pendingAction().content()).isEqualTo("월요일");
		assertThat(result).contains("\"sourceCount\":0");
	}

	@Test
	@DisplayName("이번 답변에서 본 자료를 본문 아래에 출처로 붙이고 같은 자료는 한 번만 붙인다")
	void appendsSourcesOnce() {
		final ToolCallCollector collector = new ToolCallCollector();
		collector.addSource(source(AgentSourceType.MEETING, 5L, "12월 주간회의", null));
		collector.addSource(source(AgentSourceType.KB, 3L, "출장 정산 기준", 2));
		collector.addSource(source(AgentSourceType.MEETING, 5L, "12월 주간회의", null));

		final String result = tool.proposeNoteDraft("회의 정리", "요약 본문", null, context(collector));

		assertThat(collector.pendingAction().content()).isEqualTo(
			"요약 본문\n\n---\n출처\n- [회의록] 12월 주간회의\n- [지식 허브] 출장 정산 기준 (v2)");
		assertThat(result).contains("\"sourceCount\":2");
	}

	@Test
	@DisplayName("출처는 최대 10건까지만 붙인다")
	void capsSources() {
		final ToolCallCollector collector = new ToolCallCollector();
		for (long id = 1; id <= 12; id++) {
			collector.addSource(source(AgentSourceType.NOTE, id, "노트" + id, null));
		}

		final String result = tool.proposeNoteDraft("정리", "본문", null, context(collector));

		final String content = collector.pendingAction().content();
		assertThat(content.lines().filter(line -> line.startsWith("- [노트]")).count()).isEqualTo(10);
		assertThat(content).contains("노트10").doesNotContain("노트11");
		assertThat(result).contains("\"sourceCount\":10");
	}

	@Test
	@DisplayName("출처 제목의 줄바꿈은 공백으로 바꾸고 너무 길면 자른다")
	void cleansSourceTitle() {
		final ToolCallCollector collector = new ToolCallCollector();
		collector.addSource(source(AgentSourceType.TASK, 1L, "첫 줄\n# 둘째 줄", null));
		collector.addSource(source(AgentSourceType.NOTE, 2L, "가".repeat(150), null));

		tool.proposeNoteDraft("정리", "본문", null, context(collector));

		final String content = collector.pendingAction().content();
		assertThat(content).contains("- [업무] 첫 줄 # 둘째 줄\n");
		assertThat(content).contains("- [노트] " + "가".repeat(100) + "…");
		assertThat(content).doesNotContain("가".repeat(101));
	}

	@Test
	@DisplayName("출처를 붙이면 본문 최대 길이를 넘는 경우에는 출처를 붙이지 않는다")
	void skipsSourcesWhenTooLong() {
		final ToolCallCollector collector = new ToolCallCollector();
		collector.addSource(source(AgentSourceType.NOTE, 1L, "노트", null));
		final String longContent = "가".repeat(AgentPendingAction.MAX_CONTENT_LENGTH - 5);

		final String result = tool.proposeNoteDraft("정리", longContent, null, context(collector));

		assertThat(result).contains("PROPOSED").contains("\"sourceCount\":0");
		assertThat(collector.pendingAction().content()).isEqualTo(longContent);
	}

	private static AgentSource source(final AgentSourceType type, final long id, final String title,
		final Integer versionNo) {
		return new AgentSource(type, id, title, versionNo, null);
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, 7L,
			ToolContextKeys.COLLECTOR, collector));
	}
}
