-- FR-PRJ-18: PM 프로젝트 삭제(소프트 삭제). 삭제된 프로젝트는 목록·상세에서 숨긴다.
ALTER TABLE projects ADD COLUMN deleted_at TIMESTAMP(6) WITH TIME ZONE;
CREATE INDEX idx_projects_deleted_at ON projects (deleted_at);
