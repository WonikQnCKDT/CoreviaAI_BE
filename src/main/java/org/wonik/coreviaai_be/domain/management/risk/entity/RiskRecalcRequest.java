package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RecalcReason;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 프로젝트 하나의 재계산 대기 항목(recalc_request). 프로젝트당 한 줄이며, 워커가 처리하면 지운다.
 * 입력 변경 시 같은 트랜잭션에서 넣고, 처리 중 다시 요청되면 requested_at이 바뀌어 지우지 않는다.
 */
@Getter
@Entity
@Table(name = "recalc_request")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskRecalcRequest {

	@Id
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "reason", nullable = false, length = 30)
	private RecalcReason reason;

	@Column(name = "requested_at", nullable = false)
	private Instant requestedAt;

	@Column(name = "attempt_count", nullable = false)
	private int attemptCount;

	@Column(name = "last_failed_at")
	private Instant lastFailedAt;
}
