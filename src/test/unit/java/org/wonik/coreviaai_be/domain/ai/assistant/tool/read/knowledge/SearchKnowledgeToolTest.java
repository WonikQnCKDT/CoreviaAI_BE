package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeEvidenceFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteFinder;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;

class SearchKnowledgeToolTest {

	private final KnowledgeEvidenceFinder finder = mock(KnowledgeEvidenceFinder.class);
	private final KnowledgeHubCompanyNoteFinder companyNoteFinder = mock(KnowledgeHubCompanyNoteFinder.class);
	private final SearchKnowledgeTool tool = new SearchKnowledgeTool(finder, companyNoteFinder, new AssistantTextMasker("가상상호"));
	private final ToolCallCollector collector = new ToolCallCollector();

	@Test
	@DisplayName("승인된 문서의 제목과 발췌문도 가리고 출처에는 원제목을 유지한다")
	void masksKnowledgeBeforeExcerpt() {
		when(finder.find(4L, "일정")).thenReturn(List.of(
			new KnowledgeEvidence(11L, 3, "가상상호 일정", "공정명: 가상공정", 1)));

		final String result = tool.searchKnowledge("일정", context());

		assertThat(result).contains("**** 일정", "공정명: ****").doesNotContain("가상상호", "가상공정");
		assertThat(collector.sources().get(0).title()).isEqualTo("가상상호 일정");
	}

	@Test
	@DisplayName("전사 공용 문서를 승인 문서보다 앞에 두고, ID가 같아도 종류로 구분한다")
	void findsCompanyNotesFirst() {
		final VersionedNote company = companyNote(11L, "네이버 오픈 API 종류", "가상상호가 쓰는 검색 API");
		when(companyNoteFinder.find("네이버 API")).thenReturn(List.of(company));
		when(finder.find(4L, "네이버 API")).thenReturn(List.of(new KnowledgeEvidence(11L, 3, "권한 검증 절차", "본문", 0)));

		final String result = tool.searchKnowledge("네이버 API", context());

		assertThat(result).contains(
			"{\"sourceType\":\"COMPANY_NOTE\",\"id\":11,\"title\":\"네이버 오픈 API 종류\",\"excerpt\":\"****가 쓰는 검색 API\"}"
				+ ",{\"sourceType\":\"KB\",\"id\":11,\"title\":\"권한 검증 절차\"");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.COMPANY_NOTE, 11L, "네이버 오픈 API 종류", 2, null),
			new AgentSource(AgentSourceType.KB, 11L, "권한 검증 절차", 3, null));
	}

	@Test
	@DisplayName("두 종류를 합쳐 최대 5건만 돌려주고 출처도 그만큼만 남긴다")
	void limitsTotal() {
		final VersionedNote company = companyNote(1L, "보안 규정", "본문");
		when(companyNoteFinder.find("보안")).thenReturn(List.of(company));
		when(finder.find(4L, "보안")).thenReturn(LongStream.rangeClosed(11, 15)
			.mapToObj(id -> new KnowledgeEvidence(id, 1, "보안 문서 " + id, "본문", 1)).toList());

		final String result = tool.searchKnowledge("보안", context());

		assertThat(result).contains("보안 문서 14").doesNotContain("보안 문서 15");
		assertThat(collector.sources()).hasSize(SearchKnowledgeTool.LIMIT);
	}

	private ToolContext context() {
		return new ToolContext(Map.of(ToolContextKeys.USER_ID, 4L, ToolContextKeys.COLLECTOR, collector));
	}

	private static VersionedNote companyNote(final Long id, final String title, final String content) {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(id);
		when(note.getTitle()).thenReturn(title);
		when(note.getContent()).thenReturn(content);
		return new VersionedNote(note, 100L, 2);
	}
}
