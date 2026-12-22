-- SCRUM-89: 자동 분석도 계산 당시 입력을 저장할 수 있도록 한다.
-- V96은 변경하지 않는다. 기존 결과 전용 자동 스냅샷과 수동 스냅샷은 그대로 보존한다.
ALTER TABLE risk_snapshot DROP CONSTRAINT ck_risk_snapshot_manual_analysis;

ALTER TABLE risk_snapshot
    ADD CONSTRAINT ck_risk_snapshot_analysis_input
    CHECK (
        (analysis_requested_by IS NULL AND analysis_input IS NULL)
        OR (
            analysis_input IS NOT NULL
            AND analysis_start_date IS NOT NULL
            AND analysis_end_date IS NOT NULL
            AND (analysis_requested_by IS NULL OR analysis_requested_by > 0)
        )
    );

-- 원본 없는 기존 최신 분석은 정상 재계산 대상으로 한 번만 등록한다.
-- 과거 스냅샷이나 기존 대기 요청(실패 횟수 포함)은 변경하지 않는다.
-- 완료/취소/삭제 프로젝트의 실제 계산 여부는 기존 RiskInputLoader가 판단한다.
INSERT INTO recalc_request (project_id, reason, requested_at, attempt_count, last_failed_at)
SELECT l.project_id, 'DAILY_BATCH', CURRENT_TIMESTAMP, 0, NULL
FROM project_risk_latest l
JOIN risk_snapshot s ON s.id = l.snapshot_id AND s.project_id = l.project_id
WHERE s.analysis_input IS NULL
  AND NOT EXISTS (SELECT 1 FROM recalc_request r WHERE r.project_id = l.project_id)
ON CONFLICT DO NOTHING;
