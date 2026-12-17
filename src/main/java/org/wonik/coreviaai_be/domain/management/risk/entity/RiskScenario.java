package org.wonik.coreviaai_be.domain.management.risk.entity;

import java.time.Instant;
import java.util.Objects;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 리스크 개선 시나리오.
 *
 * 저장된 기준 분석과 가상 변경 조건,
 * 시뮬레이션 결과를 함께 보존한다.
 *
 * 실제 프로젝트 업무와 기준 분석을 변경하지 않는다.
 */
@Getter
@Entity
@Table(name = "risk_scenario")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskScenario {

    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 대상 프로젝트 ID.
     */
    @Column(
            name = "project_id",
            nullable = false,
            updatable = false)
    private Long projectId;

    /**
     * 시나리오의 기준 분석 스냅샷 ID.
     */
    @Column(
            name = "base_snapshot_id",
            nullable = false,
            updatable = false)
    private Long baseSnapshotId;

    /**
     * 사용자가 지정한 시나리오 이름.
     */
    @Column(
            name = "name",
            nullable = false,
            length = MAX_NAME_LENGTH,
            updatable = false)
    private String name;

    /**
     * 가상 변경 조건 목록.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "changes",
            nullable = false,
            updatable = false)
    private String changes;

    /**
     * 시뮬레이션 변경 전후 분석 결과.
     *
     * 저장 이후 현재 업무 데이터가 변경되더라도
     * 저장 당시 계산 결과를 유지한다.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "result",
            nullable = false,
            updatable = false)
    private String result;

    /**
     * 시나리오를 저장한 사용자 ID.
     */
    @Column(
            name = "created_by",
            nullable = false,
            updatable = false)
    private Long createdBy;

    /**
     * 시나리오 저장 일시.
     */
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false)
    private Instant createdAt;

    public RiskScenario(

            final Long projectId,

            final Long baseSnapshotId,

            final String name,

            final String changes,

            final String result,

            final Long createdBy,

            final Instant createdAt) {

        if (projectId == null || projectId <= 0) {

            throw new IllegalArgumentException(
                    "프로젝트 ID가 올바르지 않습니다.");
        }

        if (baseSnapshotId == null
                || baseSnapshotId <= 0) {

            throw new IllegalArgumentException(
                    "기준 스냅샷 ID가 올바르지 않습니다.");
        }

        if (name == null
                || name.isBlank()
                || name.strip().length()
                        > MAX_NAME_LENGTH) {

            throw new IllegalArgumentException(
                    "시나리오 이름은 1자 이상 100자 이하여야 합니다.");
        }

        if (changes == null || changes.isBlank()) {

            throw new IllegalArgumentException(
                    "시나리오 변경 조건은 필수입니다.");
        }

        if (result == null || result.isBlank()) {

            throw new IllegalArgumentException(
                    "시뮬레이션 결과는 필수입니다.");
        }

        if (createdBy == null || createdBy <= 0) {

            throw new IllegalArgumentException(
                    "저장 사용자 ID가 올바르지 않습니다.");
        }

        this.projectId = projectId;

        this.baseSnapshotId = baseSnapshotId;

        this.name = name.strip();

        this.changes = changes;

        this.result = result;

        this.createdBy = createdBy;

        this.createdAt =
                Objects.requireNonNull(
                        createdAt,
                        "시나리오 저장 일시는 필수입니다.");
    }
}