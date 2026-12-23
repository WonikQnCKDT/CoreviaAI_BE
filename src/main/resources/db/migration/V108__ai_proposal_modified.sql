-- NFR-11 제안 승인률·수정률 수집(SCRUM-160). 사람이 AI 제안을 고치거나 일부만 받아들였는지를 남긴다.
--   WBS 초안은 ai_drafts.status = 'PARTIALLY_ACCEPTED'로 이미 구분하므로 바꾸지 않는다.
-- 기존 데이터 영향: 이미 수락·저장된 행은 수정 여부를 알 수 없어 false(수정 안 함)로 본다.
-- 되돌릴 때는 두 컬럼을 지우는 새 버전을 추가한다(roll-forward).
ALTER TABLE task_elaboration_drafts ADD COLUMN modified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE project_note_reports ADD COLUMN modified BOOLEAN NOT NULL DEFAULT FALSE;
