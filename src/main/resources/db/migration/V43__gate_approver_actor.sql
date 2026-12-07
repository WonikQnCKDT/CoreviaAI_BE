ALTER TABLE project_phases ADD COLUMN gate_approver_actor VARCHAR(30);
UPDATE project_phases SET gate_approver_user_id = NULL WHERE gate_approver_user_id IS NOT NULL;
