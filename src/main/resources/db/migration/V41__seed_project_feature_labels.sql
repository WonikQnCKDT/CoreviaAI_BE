-- FR-PRJ-06 프로젝트 기능 라벨(노트·캘린더·파일·노트 메뉴).
--   text_ko는 FE 기본 한국어 문구를 그대로 넣고, text_en·text_zh_tw는 NULL로 비워 둔다.
-- 기존 데이터 영향: 없는 키만 추가한다. 이미 있는 키는 ON CONFLICT DO NOTHING으로 건너뛴다.
-- 되돌릴 때는 이 마이그레이션으로 추가한 라벨을 정리하는 새 버전을 추가한다(roll-forward).

INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('menu.project.files', '파일', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('menu.project.projectNotes', '노트', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('project.feature.note', '노트', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('project.feature.calendar', '캘린더', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('project.featureDesc.note', '프로젝트 노트를 이 프로젝트에서만 엽니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('project.featureDesc.calendar', '프로젝트 캘린더는 다음 버전에서 지원할 예정이에요.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;
