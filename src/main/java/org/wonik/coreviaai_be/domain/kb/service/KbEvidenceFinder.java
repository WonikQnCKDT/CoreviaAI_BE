package org.wonik.coreviaai_be.domain.kb.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.kb.policy.KbKeywordExtractor;
import org.wonik.coreviaai_be.domain.kb.service.result.KbEvidence;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.pagination.CursorPageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 질문에 답할 근거 문서를 지식 허브에서 찾는다(FR-KB-03).
 * 열람 권한과 "승인된 버전만 공개" 규칙은 KnowledgeHubBrowseService가 이미 지키므로 여기서 다시 만들지 않는다.
 * 핵심 단어마다 검색해서 여러 단어에 걸린 문서를 앞에 두고, 걸린 개수가 같으면 최근 문서를 앞에 둔다.
 */
@Service
@RequiredArgsConstructor
public class KbEvidenceFinder {

	/** AI에게 보낼 근거 문서의 최대 개수. 많을수록 비용이 늘고 답이 흐려진다. */
	public static final int MAX_EVIDENCES = 5;
	/** 핵심 단어 하나당 읽어 오는 문서 수 */
	private static final int PER_KEYWORD_SIZE = 10;

	private final KbKeywordExtractor keywordExtractor;
	private final KnowledgeHubBrowseService browseService;

	public List<KbEvidence> find(final Long viewerId, final String question) {
		final Map<Long, KnowledgeHubEntryView> entries = new LinkedHashMap<>();
		final Map<Long, Integer> hitCounts = new HashMap<>();
		for (final String keyword : keywordExtractor.extract(question)) {
			final List<KnowledgeHubEntryView> found = browseService
				.browse(viewerId, keyword, new CursorPageRequest(null, PER_KEYWORD_SIZE))
				.items();
			for (final KnowledgeHubEntryView entry : found) {
				entries.putIfAbsent(entry.registrationId(), entry);
				hitCounts.merge(entry.registrationId(), 1, Integer::sum);
			}
		}
		return entries.values().stream()
			.sorted(Comparator.comparing((KnowledgeHubEntryView entry) -> hitCounts.get(entry.registrationId()))
				.reversed()
				.thenComparing(KnowledgeHubEntryView::registrationId, Comparator.reverseOrder()))
			.limit(MAX_EVIDENCES)
			.map(entry -> new KbEvidence(entry.registrationId(), entry.versionNo(), entry.title(), entry.content(),
				hitCounts.get(entry.registrationId())))
			.toList();
	}
}