-- SCRUM-190 FR-PSN-03: 업무일지를 프로젝트 노트로 작성할 때 프로젝트를 기록한다.
-- NULL이면 개인 노트(본인만 원문 조회). 값이 있으면 해당 프로젝트 PM이 원문을 조회할 수 있다(NOTE 기능 활성 프로젝트만).
-- 추가만 하는 expand 마이그레이션이다. 되돌릴 때는 새 버전으로 컬럼을 제거한다(roll-forward).

ALTER TABLE worklogs ADD COLUMN project_id BIGINT;

ALTER TABLE worklogs ADD CONSTRAINT fk_worklogs_project FOREIGN KEY (project_id) REFERENCES projects (id);

CREATE INDEX idx_worklogs_project_id_log_date ON worklogs (project_id, log_date);
