-- SCRUM-194 worklog template inputs and substitutions.
UPDATE note_templates
SET content = '# {{date}} 업무일지

- 연결 업무(선택): {{linkedTask}}
- 진척률: {{progress}}
- 소요 시간: {{duration}}
- 완료 상태: {{completion}}

## 오늘 한 일

- 

## 이슈·막힘

- ', updated_at = CURRENT_TIMESTAMP
WHERE scope = 'SYSTEM' AND kind = 'WORKLOG' AND name = '업무일지'
  AND content = '# {{date}} 업무일지

- 연결 업무(선택):
- 진척률(%):
- 소요 시간:
- 완료 상태:

## 오늘 한 일

- 

## 이슈·막힘

- ';

INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('note.server.completion', '완료 상태', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.createWorklogNote', '업무일지 만들기', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.durationMinutes', '소요 시간 (분)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.kindBlank', '빈 노트', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.kindCustom', '사용자 지정', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.kindMeeting', '회의록', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.kindWeeklyReport', '주간 보고서', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.kindWorklog', '업무일지', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.linkedTask', '연결 업무 (선택)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.progress', '진척률 (%)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.templateKind', '템플릿 종류', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.server.worklogRequired', '진척률과 소요 시간을 입력해 주세요.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;
