-- FR-PRJ-06·15 프로젝트 캘린더 등록 권한(CALENDAR_EDIT)을 WBS_EDIT과 같은 기본값으로 추가하고,
--   설정 화면 설명 문구를 "다음 버전 지원 예정"에서 실제 기능 설명으로 바꾼다.
-- 기존 데이터 영향:
--   1) 기존 프로젝트마다 CALENDAR_EDIT 행을 채운다(이미 있으면 건너뜀). 값은 V39의 WBS_EDIT 값과 같다.
--      PM ALL, 현업 담당자 NONE, 개발자 OWN, QA OWN, 부서 담당자·고객 대응 담당 NONE.
--   2) i18n 라벨 project.featureDesc.calendar 중 V41의 "다음 버전 지원 예정" 문구만 바꾼다. 다른 문구는 건드리지 않는다.
-- 되돌릴 때는 CALENDAR_EDIT 행을 지우는 새 버전을 추가한다(roll-forward).

INSERT INTO project_action_permissions (project_id, actor, action_key, scope, created_at, updated_at)
SELECT p.id, v.actor, 'CALENDAR_EDIT', v.scope, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM projects p
CROSS JOIN (VALUES
    ('PM', 'ALL'),
    ('BUSINESS_OWNER', 'NONE'),
    ('DEVELOPER', 'OWN'),
    ('QA', 'OWN'),
    ('DEPT_STAFF', 'NONE'),
    ('CUSTOMER_LIAISON', 'NONE')
) AS v(actor, scope)
WHERE NOT EXISTS (
    SELECT 1 FROM project_action_permissions x
    WHERE x.project_id = p.id AND x.actor = v.actor AND x.action_key = 'CALENDAR_EDIT'
);

UPDATE i18n_labels
SET text_ko = '중간보고·최종보고 같은 주요 일정과 업무 기간을 한 달력에서 봐요.',
    updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'project.featureDesc.calendar'
  AND text_ko = '프로젝트 캘린더는 다음 버전에서 지원할 예정이에요.';

-- FE 권한 설정 화면의 행위 이름(project.action.calendarEdit). FE 라벨 목록(docs/i18n/label-keys.md)과 맞춘다.
INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('project.action.calendarEdit', '캘린더 일정 등록', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
