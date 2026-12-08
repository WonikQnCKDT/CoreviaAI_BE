ALTER TABLE projects ADD COLUMN last_activity_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN inactive_notified_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN archived_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN delete_notified_at TIMESTAMP(6) WITH TIME ZONE;

UPDATE projects SET last_activity_at = created_at WHERE last_activity_at IS NULL;
ALTER TABLE projects ALTER COLUMN last_activity_at SET NOT NULL;

CREATE INDEX idx_projects_inactive_lifecycle ON projects (archived_at, last_activity_at);

