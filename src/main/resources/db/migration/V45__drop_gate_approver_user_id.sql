-- 게이트 승인자는 액터(gate_approver_actor, V43)로만 지정한다. 사용자 지정 컬럼과 FK를 제거한다.
ALTER TABLE project_phases DROP CONSTRAINT IF EXISTS fk_project_phases_gate_approver;
ALTER TABLE project_phases DROP COLUMN IF EXISTS gate_approver_user_id;
