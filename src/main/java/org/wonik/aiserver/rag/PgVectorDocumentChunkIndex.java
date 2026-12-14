package org.wonik.aiserver.rag;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.wonik.aiserver.rag.api.AiChunkDocument;
import org.wonik.aiserver.rag.api.AiChunkHit;
import org.wonik.aiserver.rag.api.AiChunkSourceType;
import org.wonik.aiserver.rag.api.DocumentChunkIndex;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 의미 검색 색인의 실제 구현(FR-KB-03, ERD 09 document_chunks, PostgreSQL + pgvector).
 * <p>
 * 의미 검색을 켰을 때(app.ai.rag.enabled=true)만 만들어지고, 그때는 {@link DisabledDocumentChunkIndex} 대신 쓰인다.
 * 테이블은 db/vendor/postgresql/V80이 만든다. 글을 조각으로 나누고({@link TextChunker}) 벡터로 바꿔({@link EmbeddingClient})
 * 저장하며, 질문 벡터와 코사인 거리가 가까운 조각을 찾아 원본 단위로 묶어 돌려준다.
 * <p>
 * 벡터 계산(수 초)은 트랜잭션 밖에서 하고, DB 쓰기만 짧은 트랜잭션으로 묶어 DB 연결을 오래 잡지 않는다.
 * 어떤 글을 넣을지와 질문자의 조회 권한 확인은 업무 모듈 책임이므로 여기서는 하지 않는다.
 * DB 오류는 본문을 남기지 않고 503(AI_NOT_READY)으로 알려, 호출한 쪽이 키워드 검색으로 대신하게 한다.
 */
@Component
@ConditionalOnProperty(name = "app.ai.rag.enabled", havingValue = "true")
public class PgVectorDocumentChunkIndex implements DocumentChunkIndex {

	private static final Logger log = LoggerFactory.getLogger(PgVectorDocumentChunkIndex.class);

	/** document_chunks.embedding 차원(V80의 VECTOR(1024), bge-m3) */
	static final int DIMENSION = 1024;
	/** 원본 수의 몇 배만큼 조각을 살펴볼지. 한 문서의 조각 여러 개가 상위를 차지해도 원본 수가 모자라지 않게 한다 */
	static final int CANDIDATE_MULTIPLIER = 5;
	/** 한 번에 살펴보는 조각 수의 상한. HNSW 탐색 폭(hnsw.ef_search)도 같은 값으로 둔다 */
	static final int MAX_CANDIDATE_CHUNKS = 200;

	private static final String DELETE_SQL = """
		DELETE FROM document_chunks
		WHERE source_type = :sourceType AND source_id = :sourceId
		""";

	private static final String INSERT_SQL = """
		INSERT INTO document_chunks (source_type, source_id, chunk_no, content, embedding, visibility_scope, indexed_at)
		VALUES (:sourceType, :sourceId, :chunkNo, :content, CAST(:embedding AS vector), :visibilityScope, :indexedAt)
		""";

	private static final String SEARCH_SQL = """
		SELECT source_type, source_id, MAX(score) AS score
		FROM (
			SELECT source_type, source_id, 1 - (embedding <=> CAST(:query AS vector)) AS score
			FROM document_chunks
			WHERE source_type IN (:sourceTypes)
			ORDER BY embedding <=> CAST(:query AS vector)
			LIMIT :candidates
		) nearest
		GROUP BY source_type, source_id
		ORDER BY score DESC, source_id
		LIMIT :limit
		""";

	private static final String INDEXED_SOURCES_SQL = """
		SELECT source_id, MAX(indexed_at) AS indexed_at
		FROM document_chunks
		WHERE source_type = :sourceType
		GROUP BY source_id
		""";

	private static final String EF_SEARCH_SQL = "SET LOCAL hnsw.ef_search = " + MAX_CANDIDATE_CHUNKS;

	private final NamedParameterJdbcTemplate jdbc;
	private final TransactionTemplate writeTransaction;
	private final TransactionTemplate readTransaction;
	private final TextChunker chunker;
	private final EmbeddingClient embeddingClient;

	public PgVectorDocumentChunkIndex(
		final NamedParameterJdbcTemplate jdbc,
		final PlatformTransactionManager transactionManager,
		final TextChunker chunker,
		final EmbeddingClient embeddingClient) {
		this.jdbc = jdbc;
		this.writeTransaction = new TransactionTemplate(transactionManager);
		this.readTransaction = new TransactionTemplate(transactionManager);
		this.readTransaction.setReadOnly(true);
		this.chunker = chunker;
		this.embeddingClient = embeddingClient;
		if (embeddingClient.dimension() != DIMENSION) {
			log.warn("임베딩 차원({})이 document_chunks 차원({})과 달라 의미 검색을 쓰지 않습니다.",
				embeddingClient.dimension(), DIMENSION);
		}
	}

	@Override
	public boolean isAvailable() {
		return embeddingClient.dimension() == DIMENSION && embeddingClient.isAvailable();
	}

	@Override
	public void index(final AiChunkDocument document) {
		requireAvailable();
		final List<String> chunks = chunker.chunk(document.content());
		if (chunks.isEmpty()) {
			remove(document.sourceType(), document.sourceId());
			return;
		}
		final List<String> texts = chunks.stream()
			.map(chunk -> withTitle(document.title(), chunk))
			.toList();
		final List<float[]> vectors = embeddingClient.embed(texts);
		if (vectors == null || vectors.size() != chunks.size()) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}

		final OffsetDateTime indexedAt = OffsetDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
		final SqlParameterSource[] rows = new SqlParameterSource[chunks.size()];
		for (int i = 0; i < chunks.size(); i++) {
			rows[i] = new MapSqlParameterSource()
				.addValue("sourceType", document.sourceType().name())
				.addValue("sourceId", document.sourceId())
				.addValue("chunkNo", i)
				.addValue("content", chunks.get(i))
				.addValue("embedding", toVectorLiteral(vectors.get(i)))
				.addValue("visibilityScope", document.visibilityScope())
				.addValue("indexedAt", indexedAt);
		}
		final MapSqlParameterSource source = sourceParams(document.sourceType(), document.sourceId());

		run(() -> {
			writeTransaction.executeWithoutResult(status -> {
				jdbc.update(DELETE_SQL, source);
				jdbc.batchUpdate(INSERT_SQL, rows);
			});
			return null;
		});
	}

	@Override
	public void remove(final AiChunkSourceType sourceType, final Long sourceId) {
		if (sourceType == null || sourceId == null) {
			return;
		}
		final MapSqlParameterSource source = sourceParams(sourceType, sourceId);
		run(() -> jdbc.update(DELETE_SQL, source));
	}

	@Override
	public List<AiChunkHit> search(final String query, final Set<AiChunkSourceType> sourceTypes, final int limit) {
		requireAvailable();
		if (query == null || query.isBlank() || sourceTypes == null || sourceTypes.isEmpty() || limit <= 0) {
			return List.of();
		}
		final List<float[]> vectors = embeddingClient.embed(List.of(query));
		if (vectors == null || vectors.size() != 1) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final int resultLimit = Math.min(limit, MAX_CANDIDATE_CHUNKS);
		final MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("query", toVectorLiteral(vectors.get(0)))
			.addValue("sourceTypes", sourceTypes.stream().map(Enum::name).toList())
			.addValue("candidates", Math.min(MAX_CANDIDATE_CHUNKS, resultLimit * CANDIDATE_MULTIPLIER))
			.addValue("limit", resultLimit);

		final List<AiChunkHit> hits = run(() -> readTransaction.execute(status -> {
			jdbc.getJdbcOperations().execute(EF_SEARCH_SQL);
			return jdbc.query(SEARCH_SQL, params, (rs, rowNum) -> new AiChunkHit(
				AiChunkSourceType.valueOf(rs.getString("source_type")),
				rs.getLong("source_id"),
				rs.getDouble("score")));
		}));
		return hits == null ? List.of() : hits;
	}

	@Override
	public Map<Long, Instant> indexedSources(final AiChunkSourceType sourceType) {
		final Map<Long, Instant> indexed = new LinkedHashMap<>();
		if (sourceType == null) {
			return indexed;
		}
		final MapSqlParameterSource params = new MapSqlParameterSource("sourceType", sourceType.name());
		run(() -> {
			jdbc.query(INDEXED_SOURCES_SQL, params, rs -> {
				indexed.put(rs.getLong("source_id"), rs.getObject("indexed_at", OffsetDateTime.class).toInstant());
			});
			return null;
		});
		return indexed;
	}

	/** 벡터를 pgvector가 읽는 글자 형식("[0.1,0.2,...]")으로 바꾼다. 길이가 다르거나 숫자가 아니면 502로 알린다 */
	static String toVectorLiteral(final float[] vector) {
		if (vector == null || vector.length != DIMENSION) {
			throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
		}
		final StringBuilder literal = new StringBuilder(vector.length * 12).append('[');
		for (int i = 0; i < vector.length; i++) {
			if (!Float.isFinite(vector[i])) {
				throw new CustomException(ErrorCode.AI_GENERATION_FAILED);
			}
			if (i > 0) {
				literal.append(',');
			}
			literal.append(vector[i]);
		}
		return literal.append(']').toString();
	}

	/** 제목은 저장하지 않고, 벡터로 바꿀 때만 조각 앞에 붙여 검색 정확도를 높인다 */
	static String withTitle(final String title, final String chunk) {
		if (title == null || title.isBlank()) {
			return chunk;
		}
		return title.strip() + "\n\n" + chunk;
	}

	private void requireAvailable() {
		if (!isAvailable()) {
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
	}

	private static MapSqlParameterSource sourceParams(final AiChunkSourceType sourceType, final Long sourceId) {
		return new MapSqlParameterSource()
			.addValue("sourceType", sourceType.name())
			.addValue("sourceId", sourceId);
	}

	/** DB 오류는 본문·SQL 값을 로그에 남기지 않고 종류만 남긴 뒤 503으로 바꾼다 */
	private static <T> T run(final Supplier<T> work) {
		try {
			return work.get();
		} catch (DataAccessException e) {
			log.warn("document_chunks 처리에 실패했습니다: {}", e.getClass().getSimpleName());
			throw new CustomException(ErrorCode.AI_NOT_READY);
		}
	}
}

