-- 업무 담당자를 복수 지정할 수 있도록 단일 FK를 연결 테이블로 옮긴다.
CREATE TABLE wbs_task_assignees (
    task_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    CONSTRAINT pk_wbs_task_assignees PRIMARY KEY (task_id, user_id),
    CONSTRAINT fk_wbs_task_assignees_task FOREIGN KEY (task_id) REFERENCES wbs_tasks (id) ON DELETE CASCADE,
    CONSTRAINT fk_wbs_task_assignees_user FOREIGN KEY (user_id) REFERENCES users (id)
);

INSERT INTO wbs_task_assignees (task_id, user_id)
SELECT id, assignee_user_id FROM wbs_tasks WHERE assignee_user_id IS NOT NULL;

CREATE INDEX idx_wbs_task_assignees_user_id ON wbs_task_assignees (user_id, task_id);

ALTER TABLE wbs_tasks DROP CONSTRAINT fk_wbs_tasks_assignee_user;
DROP INDEX IF EXISTS idx_wbs_tasks_assignee_user_id;
DROP INDEX idx_wbs_tasks_assignee_dates;
ALTER TABLE wbs_tasks DROP COLUMN assignee_user_id;
