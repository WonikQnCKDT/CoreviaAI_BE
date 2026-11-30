-- AI WBS 초안 재사용을 위한 입력 지문(SCRUM-112). 같은 요청(프로젝트·요청자·입력 내용)이 짧은 시간 안에 다시 오면
--   AI를 다시 부르지 않고 저장된 DRAFT 초안을 돌려주기 위해 쓴다.
--   값은 입력 원문의 SHA-256 16진수 64자이며, 원문은 저장하지 않는다(ai_drafts 원칙).
--   기존 행은 NULL이라 재사용 대상이 아니다. 기존 데이터는 바꾸지 않는다.
-- 되돌릴 때는 인덱스와 컬럼을 지우는 새 버전을 추가한다(roll-forward).

ALTER TABLE ai_drafts ADD COLUMN input_hash VARCHAR(64);

CREATE INDEX idx_ai_drafts_reuse ON ai_drafts (feature, project_id, requested_by, input_hash, created_at);
