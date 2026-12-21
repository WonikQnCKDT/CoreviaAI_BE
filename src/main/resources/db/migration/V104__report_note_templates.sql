-- SCRUM-154: immutable built-ins only. Do not rewrite existing notes or saved reports.
ALTER TABLE note_templates ADD CONSTRAINT ck_note_templates_kind_v104
 CHECK (kind IN ('CUSTOM','BLANK','WORKLOG','MEETING','WEEKLY_REPORT','PROGRESS_REPORT'));
ALTER TABLE note_templates DROP CONSTRAINT ck_note_templates_kind;

UPDATE note_templates SET content = '## 회의록

| 일시 | 장소 | 진행 | 기록 |
| --- | --- | --- | --- |
| {{date}} |  |  |  |

**참석자:**

### 안건

1.

### 논의 내용

-

### 결정 사항

-

### 할 일

| 할 일 | 담당 | 기한 |
| --- | --- | --- |
|  |  |  |

### 다음 회의

- 일시:
- 안건:', updated_at = CURRENT_TIMESTAMP
WHERE scope = 'SYSTEM' AND kind = 'MEETING' AND created_by IS NULL
 AND name = '회의록' AND updated_at = created_at;

UPDATE note_templates SET content = '## 주간 보고 ({{date}})

### 이번 주 요약

-

### 이번 주 실적

| 업무 | 진척률 | 상태 | 비고 |
| --- | --- | --- | --- |
|  |  |  |  |

### 다음 주 계획

| 업무 | 목표 | 기한 |
| --- | --- | --- |
|  |  |  |

### 이슈·리스크

| 내용 | 영향 | 대응 |
| --- | --- | --- |
|  |  |  |

### 도움 필요

-', updated_at = CURRENT_TIMESTAMP
WHERE scope = 'SYSTEM' AND kind = 'WEEKLY_REPORT' AND created_by IS NULL
 AND name = '주간 보고서' AND updated_at = created_at;

INSERT INTO note_templates (scope,kind,name,content,created_at,updated_at)
SELECT 'SYSTEM','PROGRESS_REPORT','진행 보고서','## 진행 보고

| 프로젝트명 | 보고 기간 | 작성자 |
| --- | --- | --- |
|  |  |  |

### 누적 진행 현황

-

### 누적 실적

| 업무 | 진척률 | 상태 | 비고 |
| --- | --- | --- | --- |
|  |  |  |  |

### 향후 계획

| 업무 | 목표 | 기한 |
| --- | --- | --- |
|  |  |  |

### 이슈·리스크

| 내용 | 영향 | 대응 |
| --- | --- | --- |
|  |  |  |

### 도움 필요

-',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM note_templates WHERE scope='SYSTEM' AND kind='PROGRESS_REPORT');

INSERT INTO note_template_tags (template_id, tag_code)
SELECT t.id, t.kind FROM note_templates t
WHERE t.scope='SYSTEM' AND t.created_by IS NULL
 AND t.kind='PROGRESS_REPORT'
 AND NOT EXISTS (SELECT 1 FROM note_template_tags x WHERE x.template_id=t.id AND x.tag_code=t.kind);
