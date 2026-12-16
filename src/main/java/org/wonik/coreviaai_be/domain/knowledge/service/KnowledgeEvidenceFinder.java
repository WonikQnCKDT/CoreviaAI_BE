package org.wonik.coreviaai_be.domain.knowledge.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeKeywordExtractor;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeEvidence;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPageRequest;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 질문에 답할 근거 문서를 지식 허브에서 찾는다(FR-KB-03).
 * 열람 권한과 "승인된 버전만 공개" 규칙은 KnowledgeHubBrowseService가 이미 지키므로 여기서 다시 만들지 않는다.
 * <p>
 * 의미 검색(document_chunks)을 쓸 수 있으면 먼저 질문과 뜻이 비슷한 문서를 찾는다. 찾은 문서는 색인에 담긴 범위를 믿지 않고
 * KnowledgeHubBrowseService로 질문자 권한과 현재 공개 상태를 다시 확인해, 통과한 문서만 근거로 쓴다.
 * 의미 검색이 꺼져 있거나(기본값) 실패하거나 결과가 없으면 기존 키워드 검색으로 찾는다.
 * <p>
 * 키워드 검색은 핵심 단어마다 검색해서 여러 단어에 걸린 문서를 앞에 두고, 걸린 개수가 같으면 최근 문서를 앞에 둔다.
 * 의미 검색으로 찾은 문서는 비슷한 순서를 따르며, 핵심 단어로 찾은 것이 아니므로 matchedKeywords는 0이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeEvidenceFinder {

	/** AI에게 보낼 근거 문서의 최대 개수. 많을수록 비용이 늘고 답이 흐려진다. */
	public static final int MAX_EVIDENCES = 5;
	/** 핵심 단어 하나당 읽어 오는 문서 수 */
	private static final int PER_KEYWORD_SIZE = 10;
	/** 의미 검색 후보 수. 권한·공개 확인에서 빠지는 문서가 있어도 근거를 채울 수 있게 넉넉히 받는다 */
	static final int SEMANTIC_CANDIDATES = 15;

	private final KnowledgeKeywordExtractor keywordExtractor;
	private final KnowledgeHubBrowseService browseService;
	private final DocumentChunkIndex chunkIndex;

	public List<KnowledgeEvidence> find(final Long viewerId, final String question) {
		final List<KnowledgeEvidence> semantic = findBySemantic(viewerId, question);
		if (!semantic.isEmpty()) {
			return semantic;
		}
		return findByKeywords(viewerId, question);
	}

	/** 의미 검색으로 찾는다. 쓸 수 없거나 실패하면 빈 목록을 돌려주어 키워드 검색으로 넘긴다. */
	private List<KnowledgeEvidence> findBySemantic(final Long viewerId, final String question) {
		if (!chunkIndex.isAvailable()) {
			return List.of();
		}
		final List<AiChunkHit> hits;
		try {
			hits = chunkIndex.search(question, Set.of(AiChunkSourceType.KB), SEMANTIC_CANDIDATES);
		} catch (RuntimeException e) {
			log.warn("KB 의미 검색 실패, 키워드 검색으로 대신합니다. reason={}", e.getClass().getSimpleName());
			return List.of();
		}
		final List<KnowledgeEvidence> evidences = new ArrayList<>();
		for (final AiChunkHit hit : hits) {
			if (evidences.size() == MAX_EVIDENCES) {
				break;
			}
			if (hit.sourceType() != AiChunkSourceType.KB) {
				continue;
			}
			final KnowledgeHubEntryView entry;
			try {
				entry = browseService.getPublished(viewerId, hit.sourceId());
			} catch (CustomException e) {
				if (e.getErrorCode() == ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND) {
					// 색인한 뒤 공개가 끝난 문서다. 다음 동기화에서 색인에서도 빠진다
					continue;
				}
				throw e;
			}
			evidences.add(new KnowledgeEvidence(entry.registrationId(), entry.versionNo(), entry.title(), entry.content(), 0));
		}
		return evidences;
	}

	private List<KnowledgeEvidence> findByKeywords(final Long viewerId, final String question) {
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
			.map(entry -> new KnowledgeEvidence(entry.registrationId(), entry.versionNo(), entry.title(), entry.content(),
				hitCounts.get(entry.registrationId())))
			.toList();
	}
}
