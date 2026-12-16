-- 템플릿 키(template_key) 제거. 프로젝트는 템플릿 id를 참조하고, 내장 템플릿은 고정 id를 쓴다.
--   EMPTY = 1, IT_PROJECT = 2 (V25 시드 순서).
--   기존 projects.template 키 문자열은 같은 템플릿의 id로 옮긴다. 알 수 없는 키는 template_id가 비어
--   아래 NOT NULL 설정에서 실패해 마이그레이션이 멈춘다.
-- 배포 순서: 이 마이그레이션과 같은 버전의 애플리케이션을 함께 배포한다(이전 버전은 template·template_key를 읽는다).
-- 되돌릴 때는 키 컬럼을 다시 추가하고 id에서 키를 채우는 새 버전을 추가한다(roll-forward).

-- 내장 템플릿 id 확인. EMPTY=1, IT_PROJECT=2가 아니면 아래 형변환이 실패해 마이그레이션이 멈춘다.
-- (DO 블록은 테스트 DB(H2)가 지원하지 않아 쓰지 않는다.)
SELECT CAST(CASE
    WHEN (SELECT COUNT(*) FROM project_templates
          WHERE (id = 1 AND template_key = 'EMPTY') OR (id = 2 AND template_key = 'IT_PROJECT')) = 2
    THEN '1'
    ELSE 'built-in project template ids differ from EMPTY=1, IT_PROJECT=2'
END AS BIGINT);

ALTER TABLE projects ADD COLUMN template_id BIGINT;

UPDATE projects
SET template_id = (SELECT t.id FROM project_templates t WHERE t.template_key = projects.template);

ALTER TABLE projects ALTER COLUMN template_id SET NOT NULL;
ALTER TABLE projects ADD CONSTRAINT fk_projects_template FOREIGN KEY (template_id) REFERENCES project_templates (id);
ALTER TABLE projects DROP COLUMN template;

ALTER TABLE project_templates DROP CONSTRAINT uk_project_templates_template_key;
ALTER TABLE project_templates DROP COLUMN template_key;
