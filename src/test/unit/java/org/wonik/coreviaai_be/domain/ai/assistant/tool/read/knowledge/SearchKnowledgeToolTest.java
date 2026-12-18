package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

class SearchKnowledgeToolTest {

	@Test
	@DisplayName("승인된 문서의 제목과 발췌문도 가리고 출처에는 원제목을 유지한다")
	void masksKnowledgeBeforeExcerpt() {
		final KnowledgeEvidenceFinder finder = mock(KnowledgeEvidenceFinder.class);
		final SearchKnowledgeTool tool = new SearchKnowledgeTool(finder, new AssistantTextMasker("가상상호"));
		final ToolCallCollector collector = new ToolCallCollector();
		final ToolContext context = new ToolContext(Map.of(ToolContextKeys.USER_ID, 4L, ToolContextKeys.COLLECTOR, collector));
		when(finder.find(4L, "일정")).thenReturn(List.of(
			new KnowledgeEvidence(11L, 3, "가상상호 일정", "공정명: 가상공정", 1)));

		final String result = tool.searchKnowledge("일정", context);

		assertThat(result).contains("**** 일정", "공정명: ****").doesNotContain("가상상호", "가상공정");
		assertThat(collector.sources().get(0).title()).isEqualTo("가상상호 일정");
	}
}
