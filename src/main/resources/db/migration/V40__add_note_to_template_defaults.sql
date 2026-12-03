-- 프로젝트 노트(FR-PRJ-06, M)를 템플릿 기본 기능에 넣는다.
-- 관리자가 이미 고친 템플릿(기본 시드 JSON과 다름)은 그대로 둔다.
-- 되돌릴 때는 노트를 빼는 새 버전을 추가한다(roll-forward).

UPDATE project_templates
SET default_config = '{"phases":[],"actors":["PM"],"features":["KANBAN","BOARD","MEETING","ISSUE","FILE","NOTE"],"requiredDeliverables":[]}',
    updated_at = CURRENT_TIMESTAMP
WHERE template_key = 'EMPTY'
  AND default_config = '{"phases":[],"actors":["PM"],"features":["KANBAN","BOARD","MEETING","ISSUE","FILE"],"requiredDeliverables":[]}';

UPDATE project_templates
SET default_config = '{"phases":["분석","설계","개발","테스트","이행"],"actors":["PM","BUSINESS_OWNER","DEVELOPER","QA"],"features":["WBS","KANBAN","BOARD","MEETING","DELIVERABLE","ISSUE","FILE","NOTE"],"requiredDeliverables":[]}',
    updated_at = CURRENT_TIMESTAMP
WHERE template_key = 'IT_PROJECT'
  AND default_config = '{"phases":["분석","설계","개발","테스트","이행"],"actors":["PM","BUSINESS_OWNER","DEVELOPER","QA"],"features":["WBS","KANBAN","BOARD","MEETING","DELIVERABLE","ISSUE","FILE"],"requiredDeliverables":[]}';
