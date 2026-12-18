package org.wonik.coreviaai_be.domain.knowledge.indexing;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeMarkdownCleaner;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncResult;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 지식 허브에 공개 중인 승인 버전과 의미 검색 색인(document_chunks, source_type=KB)을 맞춘다(FR-KB-03).
 * <p>
 * 지식 허브 코드는 고치지 않고 읽기만 한다. 승인 목록과 색인 목록을 비교해서
 * 새로 승인된 문서는 넣고, 다시 승인된 문서(승인 시각이 색인 시각보다 늦음)는 바꾸고, 공개가 끝난 문서는 뺀다.
 * 승인 직후 바로가 아니라 다음 동기화 때 반영되며, 그 사이에는 기존 키워드 검색이 찾는다.
 * <p>
 * 한 문서가 실패해도 나머지는 계속하고, 실패한 문서는 다음 동기화에서 다시 시도한다.
 * 임베딩이 CPU를 오래 쓰지 않도록 한 번에 넣는 문서 수를 제한한다.
 * 임베딩 시간 동안 DB 연결을 잡고 있지 않도록 이 메서드는 트랜잭션으로 묶지 않는다(조회는 저장소 메서드 단위로 끝난다).
 * 회사 노트(승인 없이 공개)는 등록 ID가 없어 09-2 응답의 근거(registrationId)로 가리킬 수 없으므로 포함하지 않는다(PM 확인 대기).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeChunkSyncService {

	/** 지식 허브 열람 범위: 로그인한 활성 사용자 전원(KnowledgeHubBrowseService). 검색 때 권한은 다시 확인한다 */
	public static final String VISIBILITY_SCOPE = "ACTIVE_USERS";
	/** 한 번의 동기화에서 새로 넣는 문서 수의 상한. 남은 문서는 다음 동기화로 미룬다 */
	public static final int MAX_INDEX_PER_RUN = 50;
	/**
	 * 승인과 색인이 거의 동시에 일어나면 옛 버전을 색인하고도 색인 시각이 더 늦게 찍힐 수 있다.
	 * 그래서 색인 시각에서 이 시간만큼 앞까지 승인된 문서는 한 번 더 색인해 새 버전을 확실히 반영한다.
	 */
	public static final Duration RECHECK_WINDOW = Duration.ofMinutes(10);

	private final KnowledgeHubRegistrationRepository registrationRepository;
	private final NoteVersionRepository noteVersionRepository;
	private final DocumentChunkIndex chunkIndex;
	private final KnowledgeMarkdownCleaner markdownCleaner;

	public KnowledgeChunkSyncResult sync() {
		if (!chunkIndex.isAvailable()) {
			return KnowledgeChunkSyncResult.skipped();
		}
		final Map<Long, Instant> indexed = chunkIndex.indexedSources(AiChunkSourceType.KB);
		final List<KnowledgeHubRegistration> published = registrationRepository
			.findAllByStatusOrderByIdDesc(KnowledgeRegistrationStatus.APPROVED).stream()
			.filter(registration -> registration.getApprovedVersionId() != null)
			.toList();
		final Set<Long> publishedIds = published.stream()
			.map(KnowledgeHubRegistration::getId)
			.collect(Collectors.toSet());

		int removed = 0;
		int failed = 0;
		for (final Long sourceId : indexed.keySet()) {
			if (publishedIds.contains(sourceId)) {
				continue;
			}
			try {
				chunkIndex.remove(AiChunkSourceType.KB, sourceId);
				removed++;
			} catch (RuntimeException e) {
				failed++;
				log.warn("KB 색인 삭제 실패, 다음 동기화에서 다시 시도합니다. registrationId={}, reason={}",
					sourceId, e.getClass().getSimpleName());
			}
		}

		final List<KnowledgeHubRegistration> pending = published.stream()
			.filter(registration -> needsIndex(registration.getReviewedAt(), indexed.get(registration.getId())))
			.sorted(Comparator.comparing((KnowledgeHubRegistration registration) -> indexed.containsKey(registration.getId())))
			.toList();
		final List<KnowledgeHubRegistration> batch = pending.stream().limit(MAX_INDEX_PER_RUN).toList();
		final Map<Long, NoteVersion> versions = noteVersionRepository
			.findAllById(batch.stream().map(KnowledgeHubRegistration::getApprovedVersionId).toList()).stream()
			.collect(Collectors.toMap(NoteVersion::getId, Function.identity()));

		int indexedCount = 0;
		for (final KnowledgeHubRegistration registration : batch) {
			final NoteVersion version = versions.get(registration.getApprovedVersionId());
			if (version == null) {
				// 조회와 동시에 원본이 지워진 경우다. 다음 동기화에서 공개 목록에 없으면 빠진다
				failed++;
				continue;
			}
			try {
				chunkIndex.index(new AiChunkDocument(AiChunkSourceType.KB, registration.getId(), version.getTitle(),
					markdownCleaner.clean(version.getContent()), VISIBILITY_SCOPE));
				indexedCount++;
			} catch (RuntimeException e) {
				failed++;
				log.warn("KB 색인 실패, 다음 동기화에서 다시 시도합니다. registrationId={}, reason={}",
					registration.getId(), e.getClass().getSimpleName());
			}
		}
		return new KnowledgeChunkSyncResult(true, indexedCount, removed, failed, pending.size() - batch.size());
	}

	/** 아직 색인되지 않았거나, 색인 시각(여유 포함) 이후에 승인된 문서는 다시 넣는다. */
	static boolean needsIndex(final Instant reviewedAt, final Instant indexedAt) {
		if (indexedAt == null) {
			return true;
		}
		return reviewedAt != null && reviewedAt.isAfter(indexedAt.minus(RECHECK_WINDOW));
	}
}


