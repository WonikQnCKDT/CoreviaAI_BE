-- 기존 기본 시드만 수정하고 관리자가 편집한 템플릿과 프로젝트 기능은 보존한다.
UPDATE project_templates
SET default_config = '{"phases":[],"actors":["PM"],"features":["BOARD","MEETING","ISSUE","FILE","NOTE"],"requiredDeliverables":[]}',
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE template_key = 'EMPTY'
  AND default_config = '{"phases":[],"actors":["PM"],"features":["KANBAN","BOARD","MEETING","ISSUE","FILE","NOTE"],"requiredDeliverables":[]}';

-- 선택 조건 안내는 기존 라벨을 덮어쓰지 않는다.
INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('project.create.featureNeedsWbs', 'WBS를 먼저 선택해 주세요', 'Select WBS first', '請先選擇 WBS', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;
