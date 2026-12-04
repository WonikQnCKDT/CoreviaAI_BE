-- SCRUM-188 템플릿별 기본 액터·행위 권한(FR-PRJ-09, FR-PRJ-15).
-- default_config JSON에 permissions 배열을 넣으므로 컬럼 길이를 4000자에서 20000자로 늘린다.
-- 기존 행에는 permissions가 없으므로 공통 기본값(ProjectActionDefaults)을 그대로 쓴다. 데이터는 바꾸지 않는다.
-- 되돌릴 때는 길이를 줄이는 새 버전을 추가한다(roll-forward).

ALTER TABLE project_templates ALTER COLUMN default_config SET DATA TYPE VARCHAR(20000);
