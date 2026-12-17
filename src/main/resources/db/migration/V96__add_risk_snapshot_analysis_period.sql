-- SCRUM-89: 리스크 분석 기간 및 수동 분석 정보 저장

ALTER TABLE risk_snapshot
    ADD COLUMN analysis_start_date DATE;

ALTER TABLE risk_snapshot
    ADD COLUMN analysis_end_date DATE;

ALTER TABLE risk_snapshot
    ADD COLUMN analysis_requested_by BIGINT;

ALTER TABLE risk_snapshot
    ADD COLUMN analysis_input JSONB;

-- 기존 스냅샷은 분석 기간 정보가 없는 상태로 보존한다.
-- 신규 분석은 시작일과 종료일을 함께 저장한다.

ALTER TABLE risk_snapshot
    ADD CONSTRAINT ck_risk_snapshot_analysis_period
    CHECK (
        (
            analysis_start_date IS NULL
            AND analysis_end_date IS NULL
        )
        OR
        (
            analysis_start_date IS NOT NULL
            AND analysis_end_date IS NOT NULL
            AND analysis_start_date <= analysis_end_date
            AND analysis_end_date > base_date
        )
    );

-- 자동 분석은 실행자와 입력 데이터가 없다.
-- 수동 분석은 실행자, 입력 데이터 및 분석 기간이 필요하다.

ALTER TABLE risk_snapshot
    ADD CONSTRAINT ck_risk_snapshot_manual_analysis
    CHECK (
        (
            analysis_requested_by IS NULL
            AND analysis_input IS NULL
        )
        OR
        (
            analysis_requested_by IS NOT NULL
            AND analysis_requested_by > 0
            AND analysis_input IS NOT NULL
            AND analysis_start_date IS NOT NULL
            AND analysis_end_date IS NOT NULL
        )
    );