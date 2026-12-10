-- 지식 허브에서 노트로 가져온 문서의 표시명과 승인 버전을 출처 링크에 고정한다.
ALTER TABLE note_links ADD COLUMN source_title VARCHAR(200);
ALTER TABLE note_links ADD COLUMN source_version_id BIGINT;
ALTER TABLE note_links ADD COLUMN source_version_no INT;

INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('note.copySelected', '선택한 내용 내 노트로', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.copyWhole', '전체 문서 내 노트로', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.copying', '노트로 가져오는 중', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.sourceTitle', '원본 출처', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.sourceImported', '가져온 날짜 {date}', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.sourceVersion', '버전 {number}', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('note.copySaved', '지식 문서를 내 노트로 가져왔습니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;
