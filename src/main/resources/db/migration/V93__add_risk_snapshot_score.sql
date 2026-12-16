-- SCRUM-89: 기존 분석 스냅샷에 종합 위험 점수 및 산정 근거 추가.
-- 과거 스냅샷은 미산정(NULL) 유지. 계산·저장 연동은 후속 변경.
-- NUMERIC 정밀도는 PostgreSQL과 H2에서 동일하게 지정한다.
ALTER TABLE risk_snapshot ADD COLUMN risk_score NUMERIC(38, 30);
ALTER TABLE risk_snapshot ADD COLUMN score_basis JSONB;
ALTER TABLE risk_snapshot ADD CONSTRAINT ck_risk_snapshot_score_pair CHECK (
    (risk_score IS NULL AND score_basis IS NULL)
    OR (risk_score IS NOT NULL AND score_basis IS NOT NULL
        AND risk_score BETWEEN 0 AND 100)
);
-- JSON 객체 및 필수 필드는 점수 저장 계층에서 검증한다.
