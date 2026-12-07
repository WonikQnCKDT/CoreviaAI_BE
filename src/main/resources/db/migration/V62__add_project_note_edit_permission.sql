-- Add project note writing to the existing actor permission matrix.
INSERT INTO project_action_permissions (project_id, actor, action_key, scope, created_at, updated_at)
SELECT p.id, v.actor, 'NOTE_EDIT', v.scope, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM projects p
CROSS JOIN (VALUES
    ('PM', 'ALL'),
    ('BUSINESS_OWNER', 'OWN'),
    ('DEVELOPER', 'OWN'),
    ('QA', 'OWN'),
    ('DEPT_STAFF', 'NONE'),
    ('CUSTOMER_LIAISON', 'NONE')
) AS v (actor, scope);
