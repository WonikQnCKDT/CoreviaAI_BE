-- Existing project roots only. Preserve custom names and notes.
INSERT INTO note_folders (user_id, project_id, parent_id, name, sort_order, is_default, created_at, updated_at)
SELECT r.user_id, r.project_id, r.id, '진행보고서',
       COALESCE((SELECT MAX(f.sort_order) FROM note_folders f WHERE f.parent_id = r.id), -1) + 1,
       TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM note_folders r
WHERE r.project_id IS NOT NULL AND r.parent_id IS NULL AND r.is_default = TRUE
  AND NOT EXISTS (
      SELECT 1 FROM note_folders c
      WHERE c.parent_id = r.id AND REPLACE(c.name, ' ', '') = '진행보고서'
  );
