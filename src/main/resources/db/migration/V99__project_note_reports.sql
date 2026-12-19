CREATE TABLE project_note_reports (
    id UUID PRIMARY KEY,
    project_id BIGINT NOT NULL REFERENCES projects(id),
    author_id BIGINT NOT NULL,
    kind VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    metrics TEXT,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE,
    used_personal BOOLEAN NOT NULL,
    ranked BOOLEAN NOT NULL,
    note_id BIGINT UNIQUE REFERENCES notes(id) ON DELETE SET NULL,
    revision BIGINT NOT NULL,
    CHECK (period_start <= period_end)
);
CREATE INDEX idx_project_note_reports_published ON project_note_reports(project_id,published_at,id);
