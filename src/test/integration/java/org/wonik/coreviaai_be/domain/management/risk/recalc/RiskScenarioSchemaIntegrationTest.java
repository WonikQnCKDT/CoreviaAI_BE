package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import java.sql.SQLException;

import org.junit.jupiter.api.Test;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * 리스크 개선 시나리오 DB 스키마 검증.
 */
class RiskScenarioSchemaIntegrationTest {

    @Test
    void supportsMultipleScenariosAndRejectsInvalidReferences()
            throws Exception {

        try (
                var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:risk_scenario_schema;MODE=PostgreSQL",
                                "sa",
                                "");

                var statement =
                        connection.createStatement()
        ) {

            // 기존 프로젝트 테이블의 최소 구조
            statement.execute("""
                    CREATE TABLE projects (
                        id BIGINT PRIMARY KEY
                    )
                    """);

            statement.executeUpdate("""
                    INSERT INTO projects (id)
                    VALUES (1), (2)
                    """);

            // 실제 기존 스냅샷 및 분석 기간 마이그레이션 적용
            new ResourceDatabasePopulator(

                    new ClassPathResource(
                            "db/migration/V79__create_risk_recalc_and_snapshot.sql"),

                    new ClassPathResource(
                            "db/migration/V96__add_risk_snapshot_analysis_period.sql")

            ).populate(connection);

            // 신규 시나리오 마이그레이션 적용
            new ResourceDatabasePopulator(

                    new ClassPathResource(
                            "db/migration/V97__create_risk_scenario.sql")

            ).populate(connection);

            // 프로젝트별 기준 분석 스냅샷 생성
            statement.executeUpdate("""
                    INSERT INTO risk_snapshot (

                        id,
                        project_id,
                        base_date,
                        calculated_at,
                        rule_version,
                        project_planned_end,
                        project_expected_end,
                        project_delay_days,
                        task_count,
                        analysis_start_date,
                        analysis_end_date,
                        analysis_requested_by,
                        analysis_input

                    ) VALUES (

                        10,
                        1,
                        DATE '2026-12-09',
                        CURRENT_TIMESTAMP,
                        'TEST-RULE',
                        DATE '2026-12-18',
                        DATE '2026-12-21',
                        1,
                        2,
                        DATE '2026-12-10',
                        DATE '2026-12-16',
                        11,
                        CAST('{}' AS JSONB)

                    ), (

                        20,
                        2,
                        DATE '2026-12-09',
                        CURRENT_TIMESTAMP,
                        'TEST-RULE',
                        DATE '2026-12-18',
                        DATE '2026-12-18',
                        0,
                        2,
                        DATE '2026-12-10',
                        DATE '2026-12-16',
                        12,
                        CAST('{}' AS JSONB)
                    )
                    """);

            final String insert = """
                    INSERT INTO risk_scenario (

                        project_id,
                        base_snapshot_id,
                        name,
                        changes,
                        result,
                        created_by,
                        created_at

                    ) VALUES
                    """;

            // 동일 기준 스냅샷에 여러 시나리오 저장 가능
            statement.executeUpdate(
                    insert + """
                    (
                        1,
                        10,
                        '지원 인력 투입',
                        CAST('[{"type":"SUPPORT"}]' AS JSONB),
                        CAST('{"riskReduction":22}' AS JSONB),
                        11,
                        CURRENT_TIMESTAMP
                    )
                    """);

            statement.executeUpdate(
                    insert + """
                    (
                        1,
                        10,
                        '담당자 재배정',
                        CAST('[{"type":"ASSIGNEES"}]' AS JSONB),
                        CAST('{"riskReduction":12}' AS JSONB),
                        11,
                        CURRENT_TIMESTAMP
                    )
                    """);

            // 다른 프로젝트의 스냅샷 사용 금지
            assertThatThrownBy(() ->
                    statement.executeUpdate(
                            insert + """
                            (
                                1,
                                20,
                                '다른 프로젝트 스냅샷',
                                CAST('[]' AS JSONB),
                                CAST('{}' AS JSONB),
                                11,
                                CURRENT_TIMESTAMP
                            )
                            """))
                    .isInstanceOf(SQLException.class);

            // 존재하지 않는 스냅샷 사용 금지
            assertThatThrownBy(() ->
                    statement.executeUpdate(
                            insert + """
                            (
                                1,
                                999,
                                '존재하지 않는 스냅샷',
                                CAST('[]' AS JSONB),
                                CAST('{}' AS JSONB),
                                11,
                                CURRENT_TIMESTAMP
                            )
                            """))
                    .isInstanceOf(SQLException.class);

            // 빈 시나리오 이름 금지
            assertThatThrownBy(() ->
                    statement.executeUpdate(
                            insert + """
                            (
                                1,
                                10,
                                ' ',
                                CAST('[]' AS JSONB),
                                CAST('{}' AS JSONB),
                                11,
                                CURRENT_TIMESTAMP
                            )
                            """))
                    .isInstanceOf(SQLException.class);

            // 부적절한 저장 사용자 ID 금지
            assertThatThrownBy(() ->
                    statement.executeUpdate(
                            insert + """
                            (
                                1,
                                10,
                                '잘못된 사용자',
                                CAST('[]' AS JSONB),
                                CAST('{}' AS JSONB),
                                0,
                                CURRENT_TIMESTAMP
                            )
                            """))
                    .isInstanceOf(SQLException.class);

            // 정상적인 시나리오만 저장되어 있는지 확인
            try (
                    var result =
                            statement.executeQuery("""
                                    SELECT
                                        id,
                                        name,
                                        changes,
                                        result

                                    FROM risk_scenario

                                    WHERE project_id = 1

                                    AND base_snapshot_id = 10

                                    ORDER BY id
                                    """)
            ) {

                assertThat(result.next())
                        .isTrue();

                assertThat(result.getLong("id"))
                        .isPositive();

                assertThat(result.getString("name"))
                        .isEqualTo("지원 인력 투입");

                assertThat(result.getString("changes"))
                        .contains("SUPPORT");

                assertThat(result.getString("result"))
                        .contains("riskReduction");

                assertThat(result.next())
                        .isTrue();

                assertThat(result.getString("name"))
                        .isEqualTo("담당자 재배정");

                assertThat(result.getString("changes"))
                        .contains("ASSIGNEES");

                assertThat(result.next())
                        .isFalse();
            }

            // 기준 분석 스냅샷이 변경되지 않았는지 확인
            try (
                    var result =
                            statement.executeQuery("""
                                    SELECT COUNT(*)
                                    FROM risk_snapshot
                                    """)
            ) {

                assertThat(result.next())
                        .isTrue();

                assertThat(result.getInt(1))
                        .isEqualTo(2);
            }
        }
    }
}