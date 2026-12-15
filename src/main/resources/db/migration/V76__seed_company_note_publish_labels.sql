INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('knowledgeHub.publishCompany', '전사에 공개', 'Publish to company', '發布到全公司', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('knowledgeHub.publishChanges', '변경사항 공개', 'Publish changes', '發布變更', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('knowledgeHub.discardCompany', '공개하지 않은 문서 변경사항을 버릴까요?', 'Discard unpublished document changes?', '要捨棄尚未發布的文件變更嗎？', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;
