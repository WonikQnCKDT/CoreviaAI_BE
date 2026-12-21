-- Preserve user-entered hours; estimated_effort remains MD (8h=1MD).
-- Existing MD-only tasks intentionally retain NULL hours.
ALTER TABLE wbs_tasks ADD COLUMN estimated_hours NUMERIC(36, 30);

ALTER TABLE wbs_tasks ADD CONSTRAINT ck_wbs_task_estimated_hours
    CHECK (estimated_hours IS NULL OR
           (estimated_hours > 0 AND estimated_hours <= 799999.2
            AND estimated_effort IS NOT NULL AND estimated_effort > 0));
