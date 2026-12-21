ALTER TABLE project_note_reports ADD COLUMN risk_snapshot_id BIGINT;
ALTER TABLE project_note_reports ADD COLUMN risk_base_date DATE;
ALTER TABLE project_note_reports ADD CONSTRAINT chk_note_report_risk_archive CHECK (
    (kind = 'RISK' AND risk_snapshot_id IS NOT NULL AND risk_base_date IS NOT NULL AND published_at IS NOT NULL AND note_id IS NULL)
    OR (kind <> 'RISK' AND risk_snapshot_id IS NULL AND risk_base_date IS NULL)
);
