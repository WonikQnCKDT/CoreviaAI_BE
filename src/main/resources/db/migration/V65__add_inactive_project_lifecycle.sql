ALTER TABLE projects ADD COLUMN last_activity_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN inactive_notified_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN archived_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE projects ADD COLUMN delete_notified_at TIMESTAMP(6) WITH TIME ZONE;

UPDATE projects SET last_activity_at = created_at WHERE last_activity_at IS NULL;
ALTER TABLE projects ALTER COLUMN last_activity_at SET NOT NULL;

CREATE INDEX idx_projects_inactive_lifecycle ON projects (archived_at, last_activity_at);

CREATE FUNCTION refresh_project_last_activity() RETURNS trigger AS $$
BEGIN
    UPDATE projects
       SET last_activity_at = GREATEST(last_activity_at, COALESCE(NEW.updated_at, NEW.created_at, CURRENT_TIMESTAMP)),
           inactive_notified_at = NULL
     WHERE id = NEW.project_id AND archived_at IS NULL;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_wbs_task_project_activity
    AFTER INSERT OR UPDATE ON wbs_tasks
    FOR EACH ROW EXECUTE FUNCTION refresh_project_last_activity();
CREATE TRIGGER trg_project_file_project_activity
    AFTER INSERT OR UPDATE ON project_files
    FOR EACH ROW EXECUTE FUNCTION refresh_project_last_activity();
CREATE TRIGGER trg_meeting_project_activity
    AFTER INSERT OR UPDATE ON meetings
    FOR EACH ROW EXECUTE FUNCTION refresh_project_last_activity();
CREATE TRIGGER trg_worklog_project_activity
    AFTER INSERT OR UPDATE ON worklogs
    FOR EACH ROW EXECUTE FUNCTION refresh_project_last_activity();
