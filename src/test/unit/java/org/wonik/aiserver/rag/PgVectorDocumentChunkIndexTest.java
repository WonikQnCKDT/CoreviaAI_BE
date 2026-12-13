package org.wonik.aiserver.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class PgVectorDocumentChunkIndexTest {

	private NamedParameterJdbcTemplate jdbc;
	private JdbcOperations jdbcOperations;
	private FakeEmbeddingClient embedding;
	private PgVectorDocumentChunkIndex index;

	@BeforeEach
	void setUp() {
		jdbc = mock(NamedParameterJdbcTemplate.class);
		jdbcOperations = mock(JdbcOperations.class);
		when(jdbc.getJdbcOperations()).thenReturn(jdbcOperations);
		embedding = new FakeEmbeddingClient();
		index = new PgVectorDocumentChunkIndex(jdbc, mock(PlatformTransactionManager.class), new TextChunker(), embedding);
	}

	@Test
	@DisplayName("벡터는 길이 1024일 때만 pgvector 글자 형식으로 바꾼다")
	void toVectorLiteral() {
		final float[] vector = new float[PgVectorDocumentChunkIndex.DIMENSION];
		Arrays.fill(vector, 0.5f);

		final String literal = PgVectorDocumentChunkIndex.toVectorLiteral(vector);

		assertThat(literal).startsWith("[0.5,").endsWith(",0.5]");
		assertThat(literal.chars().filter(c -> c == ',').count()).isEqualTo(PgVectorDocumentChunkIndex.DIMENSION - 1);
	}

	@Test
	@DisplayName("길이가 다르거나 숫자가 아닌 값이 있으면 502(AI_GENERATION_FAILED)")
	void rejectsBadVector() {
		final float[] withNaN = new float[PgVectorDocumentChunkIndex.DIMENSION];
		withNaN[3] = Float.NaN;

		assertError(() -> PgVectorDocumentChunkIndex.toVectorLiteral(new float[3]), ErrorCode.AI_GENERATION_FAILED);
		assertError(() -> PgVectorDocumentChunkIndex.toVectorLiteral(null), ErrorCode.AI_GENERATION_FAILED);
		assertError(() -> PgVectorDocumentChunkIndex.toVectorLiteral(withNaN), ErrorCode.AI_GENERATION_FAILED);
	}

	@Test
	@DisplayName("제목은 벡터로 바꿀 때만 조각 앞에 붙이고, 비어 있으면 조각만 쓴다")
	void withTitle() {
		assertThat(PgVectorDocumentChunkIndex.withTitle(" 보안 규정 ", "본문")).isEqualTo("보안 규정\n\n본문");
		assertThat(PgVectorDocumentChunkIndex.withTitle(" ", "본문")).isEqualTo("본문");
		assertThat(PgVectorDocumentChunkIndex.withTitle(null, "본문")).isEqualTo("본문");
	}

	@Test
	@DisplayName("임베딩이 준비되지 않았거나 차원이 다르면 사용 불가")
	void availability() {
		assertThat(index.isAvailable()).isTrue();

		embedding.available = false;
		assertThat(index.isAvailable()).isFalse();

		embedding.available = true;
		embedding.dimension = 768;
		assertThat(index.isAvailable()).isFalse();
	}

	@Test
	@DisplayName("색인은 같은 원본의 기존 조각을 지운 뒤 새 조각을 넣고, 제목은 저장하지 않는다")
	void indexReplacesChunks() {
		index.index(new AiChunkDocument(AiChunkSourceType.KB, 7L, "보안 규정", "외부 반출은 승인 후 가능하다.", "KB"));

		final ArgumentCaptor<SqlParameterSource[]> rows = ArgumentCaptor.forClass(SqlParameterSource[].class);
		final InOrder order = inOrder(jdbc);
		order.verify(jdbc).update(anyString(), any(SqlParameterSource.class));
		order.verify(jdbc).batchUpdate(anyString(), rows.capture());

		assertThat(rows.getValue()).hasSize(1);
		final SqlParameterSource row = rows.getValue()[0];
		assertThat(row.getValue("sourceType")).isEqualTo("KB");
		assertThat(row.getValue("sourceId")).isEqualTo(7L);
		assertThat(row.getValue("chunkNo")).isEqualTo(0);
		assertThat(row.getValue("content")).isEqualTo("외부 반출은 승인 후 가능하다.");
		assertThat(row.getValue("visibilityScope")).isEqualTo("KB");
		assertThat((String) row.getValue("embedding")).startsWith("[").endsWith("]");
		assertThat(row.getValue("indexedAt")).isInstanceOf(OffsetDateTime.class);
		assertThat(embedding.calls).containsExactly(List.of("보안 규정\n\n외부 반출은 승인 후 가능하다."));
	}

	@Test
	@DisplayName("본문이 비어 있으면 임베딩 없이 기존 조각만 지운다")
	void emptyContentOnlyRemoves() {
		index.index(new AiChunkDocument(AiChunkSourceType.KB, 7L, "제목", "  ", "KB"));

		verify(jdbc).update(anyString(), any(SqlParameterSource.class));
		verify(jdbc, never()).batchUpdate(anyString(), any(SqlParameterSource[].class));
		assertThat(embedding.calls).isEmpty();
	}

	@Test
	@DisplayName("임베딩 개수가 조각 수와 다르면 502이고 DB는 건드리지 않는다")
	void embeddingCountMismatch() {
		embedding.returnCount = 0;

		assertError(() -> index.index(new AiChunkDocument(AiChunkSourceType.KB, 7L, "제목", "본문", "KB")),
			ErrorCode.AI_GENERATION_FAILED);
		verify(jdbc, never()).update(anyString(), any(SqlParameterSource.class));
	}

	@Test
	@DisplayName("사용 불가면 색인·검색은 503이고 임베딩·DB를 부르지 않는다")
	void notAvailable() {
		embedding.available = false;

		assertError(() -> index.index(new AiChunkDocument(AiChunkSourceType.KB, 7L, "제목", "본문", "KB")),
			ErrorCode.AI_NOT_READY);
		assertError(() -> index.search("질문", Set.of(AiChunkSourceType.KB), 5), ErrorCode.AI_NOT_READY);
		assertThat(embedding.calls).isEmpty();
		verifyNoInteractions(jdbcOperations);
		verify(jdbc, never()).update(anyString(), any(SqlParameterSource.class));
	}

	@Test
	@DisplayName("질문이 비었거나 종류가 없거나 개수가 0이면 빈 목록이고 임베딩을 부르지 않는다")
	void searchEmptyInputs() {
		assertThat(index.search(" ", Set.of(AiChunkSourceType.KB), 5)).isEmpty();
		assertThat(index.search("질문", Set.of(), 5)).isEmpty();
		assertThat(index.search("질문", Set.of(AiChunkSourceType.KB), 0)).isEmpty();
		assertThat(embedding.calls).isEmpty();
	}

	@Test
	@DisplayName("검색은 원본 수의 5배 조각을 살펴보고(최대 200), 찾은 원본을 그대로 돌려준다")
	void searchReturnsHits() {
		final AiChunkHit hit = new AiChunkHit(AiChunkSourceType.KB, 7L, 0.83);
		when(jdbc.query(anyString(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<AiChunkHit>>any()))
			.thenReturn(List.of(hit));

		final List<AiChunkHit> hits = index.search("반출 절차", Set.of(AiChunkSourceType.KB), 15);

		final ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
		verify(jdbc).query(anyString(), params.capture(), ArgumentMatchers.<RowMapper<AiChunkHit>>any());
		assertThat(hits).containsExactly(hit);
		assertThat(params.getValue().getValue("candidates")).isEqualTo(75);
		assertThat(params.getValue().getValue("limit")).isEqualTo(15);
		assertThat(params.getValue().getValue("sourceTypes")).isEqualTo(List.of("KB"));
		verify(jdbcOperations).execute("SET LOCAL hnsw.ef_search = 200");
		assertThat(embedding.calls).containsExactly(List.of("반출 절차"));
	}

	@Test
	@DisplayName("요청 개수가 아주 커도 살펴보는 조각과 돌려주는 원본은 200을 넘지 않는다")
	void searchCapsLimit() {
		index.search("질문", Set.of(AiChunkSourceType.KB), 10_000);

		final ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
		verify(jdbc).query(anyString(), params.capture(), ArgumentMatchers.<RowMapper<AiChunkHit>>any());
		assertThat(params.getValue().getValue("candidates")).isEqualTo(200);
		assertThat(params.getValue().getValue("limit")).isEqualTo(200);
	}

	@Test
	@DisplayName("색인된 원본과 마지막 색인 시각을 돌려준다")
	void indexedSources() {
		final OffsetDateTime at = OffsetDateTime.of(2026, 12, 13, 1, 0, 0, 0, ZoneOffset.UTC);
		doAnswer(invocation -> {
			final RowCallbackHandler handler = invocation.getArgument(2);
			final ResultSet rs = mock(ResultSet.class);
			when(rs.getLong("source_id")).thenReturn(7L);
			when(rs.getObject("indexed_at", OffsetDateTime.class)).thenReturn(at);
			handler.processRow(rs);
			return null;
		}).when(jdbc).query(anyString(), any(SqlParameterSource.class), any(RowCallbackHandler.class));

		final Map<Long, Instant> indexed = index.indexedSources(AiChunkSourceType.KB);

		assertThat(indexed).containsExactly(Map.entry(7L, at.toInstant()));
	}

	@Test
	@DisplayName("DB 오류는 내용 없이 503(AI_NOT_READY)으로 바꿔 키워드 검색으로 대신하게 한다")
	void databaseErrorBecomesNotReady() {
		when(jdbc.update(anyString(), any(SqlParameterSource.class)))
			.thenThrow(new DataAccessResourceFailureException("연결 실패"));

		assertError(() -> index.remove(AiChunkSourceType.KB, 7L), ErrorCode.AI_NOT_READY);
	}

	private static void assertError(final ThrowingCallable call, final ErrorCode code) {
		assertThatThrownBy(call)
			.isInstanceOf(CustomException.class)
			.extracting("errorCode").isEqualTo(code);
	}

	/** 실제 모델 없이 정해진 벡터를 돌려주는 가짜 임베딩 */
	private static final class FakeEmbeddingClient implements EmbeddingClient {

		private boolean available = true;
		private int dimension = PgVectorDocumentChunkIndex.DIMENSION;
		private Integer returnCount;
		private final List<List<String>> calls = new ArrayList<>();

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public int dimension() {
			return dimension;
		}

		@Override
		public List<float[]> embed(final List<String> texts) {
			calls.add(List.copyOf(texts));
			final int count = returnCount == null ? texts.size() : returnCount;
			final List<float[]> vectors = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				final float[] vector = new float[PgVectorDocumentChunkIndex.DIMENSION];
				Arrays.fill(vector, 0.01f);
				vectors.add(vector);
			}
			return vectors;
		}
	}
}
