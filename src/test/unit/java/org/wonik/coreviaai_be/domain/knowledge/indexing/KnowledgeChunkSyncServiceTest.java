package org.wonik.coreviaai_be.domain.knowledge.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeMarkdownCleaner;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeChunkSyncResult;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;

class KnowledgeChunkSyncServiceTest {

	private static final Instant APPROVED_AT = Instant.parse("2026-12-13T00:00:00Z");

	private final KnowledgeHubRegistrationRepository registrationRepository = mock(KnowledgeHubRegistrationRepository.class);
	private final NoteVersionRepository noteVersionRepository = mock(NoteVersionRepository.class);
	private final FakeChunkIndex chunkIndex = new FakeChunkIndex();
	private final KnowledgeChunkSyncService service = new KnowledgeChunkSyncService(
		registrationRepository, noteVersionRepository, chunkIndex, new KnowledgeMarkdownCleaner());

	@Test
	@DisplayName("색인을 쓸 수 없으면 지식 허브를 읽지도 않고 건너뛴다")
	void skipsWhenIndexIsNotAvailable() {
		chunkIndex.available = false;

		assertThat(service.sync()).isEqualTo(KnowledgeChunkSyncResult.skipped());
		verifyNoInteractions(registrationRepository, noteVersionRepository);
	}

	@Test
	@DisplayName("새 승인 문서는 넣고, 다시 승인된 문서는 바꾸고, 그대로인 문서는 두고, 공개가 끝난 문서는 뺀다")
	void syncsIndexWithPublishedRegistrations() {
		givenPublished(
			registration(1L, 101L, APPROVED_AT),
			registration(2L, 102L, APPROVED_AT),
			registration(3L, 103L, APPROVED_AT.plus(Duration.ofHours(2))));
		givenVersions(
			version(101L, "배포 절차", "본문 ![화면](https://example.com/a.png)"),
			version(102L, "그대로", "본문"),
			version(103L, "재승인", "새 본문"));
		chunkIndex.indexed.put(2L, APPROVED_AT.plus(Duration.ofHours(1)));
		chunkIndex.indexed.put(3L, APPROVED_AT.plus(Duration.ofHours(1)));
		chunkIndex.indexed.put(9L, APPROVED_AT);

		final KnowledgeChunkSyncResult result = service.sync();

		assertThat(result).isEqualTo(new KnowledgeChunkSyncResult(true, 2, 1, 0, 0));
		assertThat(chunkIndex.removedIds).containsExactly(9L);
		assertThat(chunkIndex.documents).extracting(AiChunkDocument::sourceId).containsExactlyInAnyOrder(1L, 3L);
		final AiChunkDocument first = chunkIndex.documents.stream()
			.filter(document -> document.sourceId().equals(1L)).findFirst().orElseThrow();
		assertThat(first.sourceType()).isEqualTo(AiChunkSourceType.KB);
		assertThat(first.title()).isEqualTo("배포 절차");
		assertThat(first.content()).isEqualTo("본문");
		assertThat(first.visibilityScope()).isEqualTo(KnowledgeChunkSyncService.VISIBILITY_SCOPE);
	}

	@Test
	@DisplayName("한 문서가 실패해도 나머지는 계속하고 실패 수를 센다")
	void continuesAfterFailure() {
		givenPublished(registration(1L, 101L, APPROVED_AT), registration(2L, 102L, APPROVED_AT));
		givenVersions(version(101L, "실패", "본문"), version(102L, "성공", "본문"));
		chunkIndex.failingIds.add(1L);

		final KnowledgeChunkSyncResult result = service.sync();

		assertThat(result).isEqualTo(new KnowledgeChunkSyncResult(true, 1, 0, 1, 0));
		assertThat(chunkIndex.documents).extracting(AiChunkDocument::sourceId).containsExactly(2L);
	}

	@Test
	@DisplayName("한 번에 넣는 수를 넘으면 나머지는 미루고, 아직 색인되지 않은 문서를 먼저 넣는다")
	void defersOverLimitAndIndexesNewFirst() {
		final Instant reapprovedAt = APPROVED_AT.plus(Duration.ofHours(3));
		final List<KnowledgeHubRegistration> registrations = new ArrayList<>();
		final List<NoteVersion> versions = new ArrayList<>();
		LongStream.rangeClosed(1, 60).forEach(id -> {
			registrations.add(registration(id, 1000 + id, reapprovedAt));
			versions.add(version(1000 + id, "제목" + id, "본문"));
		});
		LongStream.rangeClosed(1, 30).forEach(id -> chunkIndex.indexed.put(id, APPROVED_AT));
		givenPublished(registrations.toArray(KnowledgeHubRegistration[]::new));
		givenVersions(versions.toArray(NoteVersion[]::new));

		final KnowledgeChunkSyncResult result = service.sync();

		assertThat(result.indexed()).isEqualTo(KnowledgeChunkSyncService.MAX_INDEX_PER_RUN);
		assertThat(result.deferred()).isEqualTo(10);
		assertThat(chunkIndex.documents).filteredOn(document -> document.sourceId() > 30).hasSize(30);
	}

	@Test
	@DisplayName("승인 버전이 조회되지 않으면 실패로 세고 넘어간다")
	void countsMissingVersionAsFailure() {
		givenPublished(registration(1L, 500L, APPROVED_AT));
		givenVersions();

		assertThat(service.sync()).isEqualTo(new KnowledgeChunkSyncResult(true, 0, 0, 1, 0));
		assertThat(chunkIndex.documents).isEmpty();
	}

	@Test
	@DisplayName("색인 직전 여유 시간 안에 승인된 문서는 한 번 더 넣고, 그보다 오래된 승인은 그대로 둔다")
	void rechecksRecentlyApprovedDocuments() {
		assertThat(KnowledgeChunkSyncService.needsIndex(APPROVED_AT, null)).isTrue();
		assertThat(KnowledgeChunkSyncService.needsIndex(APPROVED_AT, APPROVED_AT.plus(Duration.ofMinutes(5)))).isTrue();
		assertThat(KnowledgeChunkSyncService.needsIndex(APPROVED_AT, APPROVED_AT.plus(Duration.ofMinutes(11)))).isFalse();
	}

	private void givenPublished(final KnowledgeHubRegistration... registrations) {
		when(registrationRepository.findAllByStatusOrderByIdDesc(KnowledgeRegistrationStatus.APPROVED))
			.thenReturn(List.of(registrations));
	}

	private void givenVersions(final NoteVersion... versions) {
		when(noteVersionRepository.findAllById(any())).thenReturn(List.of(versions));
	}

	private static KnowledgeHubRegistration registration(final Long id, final Long versionId, final Instant approvedAt) {
		final KnowledgeHubRegistration registration = KnowledgeHubRegistration.request(id + 100, 7L);
		registration.approve(versionId, 1L, approvedAt);
		ReflectionTestUtils.setField(registration, "id", id);
		return registration;
	}

	private static NoteVersion version(final Long id, final String title, final String content) {
		final NoteVersion version = NoteVersion.of(id, 1, title, content);
		ReflectionTestUtils.setField(version, "id", id);
		return version;
	}

	/** 우리가 정한 색인 계약의 가짜 구현. 넣은 문서·뺀 번호를 기록하고, 지정한 번호는 실패시킨다. */
	private static final class FakeChunkIndex implements DocumentChunkIndex {

		private boolean available = true;
		private final Map<Long, Instant> indexed = new HashMap<>();
		private final Set<Long> failingIds = new HashSet<>();
		private final List<AiChunkDocument> documents = new ArrayList<>();
		private final List<Long> removedIds = new ArrayList<>();

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public void index(final AiChunkDocument document) {
			if (failingIds.contains(document.sourceId())) {
				throw new IllegalStateException("색인 실패");
			}
			documents.add(document);
		}

		@Override
		public void remove(final AiChunkSourceType sourceType, final Long sourceId) {
			removedIds.add(sourceId);
		}

		@Override
		public List<AiChunkHit> search(final String query, final Set<AiChunkSourceType> sourceTypes, final int limit) {
			return List.of();
		}

		@Override
		public Map<Long, Instant> indexedSources(final AiChunkSourceType sourceType) {
			return indexed;
		}
	}
}
