-- V99의 note_id UNIQUE 및 ON DELETE SET NULL은 유지한다.
ALTER TABLE project_note_reports DROP CONSTRAINT chk_note_report_risk_archive;
ALTER TABLE project_note_reports ADD CONSTRAINT chk_note_report_risk_archive CHECK (
    (kind = 'RISK' AND risk_snapshot_id IS NOT NULL AND risk_base_date IS NOT NULL AND published_at IS NOT NULL)
    OR (kind <> 'RISK' AND risk_snapshot_id IS NULL AND risk_base_date IS NULL)
);
