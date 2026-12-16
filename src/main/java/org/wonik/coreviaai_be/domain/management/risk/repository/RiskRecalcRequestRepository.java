package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskRecalcRequest;

public interface RiskRecalcRequestRepository extends JpaRepository<RiskRecalcRequest, Long> {

	/**
	 * 처리할 대기 항목 한 건을 잠근다. 다른 워커가 잠근 행은 건너뛴다(SKIP LOCKED).
	 * 실패 횟수가 적은 것부터, 그 안에서는 요청 시각순으로 고른다. 실패 누적이 한도에 닿은 항목은 제외한다.
	 */
	@Query(value = """
		select * from recalc_request
		where attempt_count < :maxAttempts
		order by attempt_count, requested_at, id
		limit 1
		for update skip locked
		""", nativeQuery = true)
	Optional<RiskRecalcRequest> lockNextClaimable(@Param("maxAttempts") int maxAttempts);

	/** 처리할 대기 항목을 최대 limit건 한꺼번에 잠근다. 정렬과 제외 조건은 lockNextClaimable과 같다. */
	@Query(value = """
		select * from recalc_request
		where attempt_count < :maxAttempts
		order by attempt_count, requested_at, id
		limit :limit
		for update skip locked
		""", nativeQuery = true)
	List<RiskRecalcRequest> lockClaimableBatch(@Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

	/**
	 * 프로젝트당 한 줄을 유지한다. 이미 있으면 사유·시각을 갱신하고 실패 횟수를 0으로 되돌린다.
	 * 처리 중인 행은 잠겨 있으므로 이 갱신은 워커 커밋 뒤에 적용된다.
	 */
	@Modifying
	@Query(value = """
		insert into recalc_request (project_id, reason, requested_at, attempt_count, last_failed_at)
		values (:projectId, :reason, :requestedAt, 0, null)
		on conflict (project_id) do update
		set reason = excluded.reason,
		    requested_at = excluded.requested_at,
		    attempt_count = 0,
		    last_failed_at = null
		""", nativeQuery = true)
	int upsert(@Param("projectId") Long projectId,
	           @Param("reason") String reason,
	           @Param("requestedAt") Instant requestedAt);

	/** 계산과 저장이 끝난 항목만 지운다. 처리 중 다시 요청되어 requested_at이 바뀌었으면 남긴다. */
	@Modifying
	@Query("delete from RiskRecalcRequest r where r.id = :id and r.requestedAt = :requestedAt")
	int deleteClaimed(@Param("id") Long id, @Param("requestedAt") Instant requestedAt);

	@Modifying
	@Query("update RiskRecalcRequest r set r.attemptCount = r.attemptCount + 1, r.lastFailedAt = :at where r.id = :id")
	int markFailed(@Param("id") Long id, @Param("at") Instant at);
}
