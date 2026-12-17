package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.math.BigDecimal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 담당자 한 명의 과부하 결과(person_load_result). 여러 프로젝트를 합산한 개인 단위 값이다.
 * 조회 권한은 API 계층에서 따로 제한해야 한다.
 */
@Getter
@Entity
@Table(name = "person_load_result")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskPersonLoadResult {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "snapshot_id", nullable = false)
	private Long snapshotId;

	@Column(name = "person_id", nullable = false)
	private Long personId;

	@Column(name = "w01_load_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal w01;

	@Column(name = "w02_capacity_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal w02;

	@Column(name = "w03_excess_md", nullable = false, precision = 10, scale = 2)
	private BigDecimal w03;

	@Column(name = "w04_load_rate", precision = 10, scale = 2)
	private BigDecimal w04;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "judgment", nullable = false, length = 30)
	private OverloadJudge.Judgment judgment;

	public RiskPersonLoadResult(
		final Long snapshotId,
		final Long personId,
		final BigDecimal w01,
		final BigDecimal w02,
		final BigDecimal w03,
		final BigDecimal w04,
		final OverloadJudge.Judgment judgment
	) {
		this.snapshotId = snapshotId;
		this.personId = personId;
		this.w01 = w01;
		this.w02 = w02;
		this.w03 = w03;
		this.w04 = w04;
		this.judgment = judgment;
	}
}
