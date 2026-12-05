-- Preserve the complete actor set on member role-change history (SCRUM-186).
ALTER TABLE project_member_histories ADD COLUMN before_actors VARCHAR(300);
ALTER TABLE project_member_histories ADD COLUMN after_actors VARCHAR(300);

-- Keep old single-role records readable as one-element actor sets.
UPDATE project_member_histories
SET before_actors = CAST(before_actor AS VARCHAR(30))
WHERE before_actor IS NOT NULL;

UPDATE project_member_histories
SET after_actors = CAST(after_actor AS VARCHAR(30))
WHERE after_actor IS NOT NULL;
