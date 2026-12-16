package org.wonik.global.idempotency;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

	Optional<IdempotencyRecord> findByUserIdAndRequestScopeAndRequestId(Long userId, String requestScope,
		String requestId);

	@Modifying
	@Query("delete from IdempotencyRecord r where r.expiresAt <= :now")
	int deleteExpiredAt(@Param("now") Instant now);
}
