-- Project-owned note folders. Existing personal folder ownership remains unchanged.
ALTER TABLE note_folders ADD COLUMN project_id BIGINT;
ALTER TABLE note_folders ADD CONSTRAINT fk_note_folders_project FOREIGN KEY (project_id) REFERENCES projects (id);
CREATE INDEX idx_note_folders_project_parent ON note_folders (project_id, parent_id, sort_order, id);
CREATE UNIQUE INDEX uk_note_folders_project_default_root ON note_folders (project_id) WHERE project_id IS NOT NULL AND parent_id IS NULL AND is_default = TRUE;