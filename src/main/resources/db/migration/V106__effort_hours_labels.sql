-- SCRUM-89 / NFR-20: Korean labels for hour-based effort entry.
INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('wbs.form.hours', '예상 소요 시간 (h, 선택)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursHint', '1MD = 8시간. MD는 서버가 시간 / 8을 소수 첫째 자리까지 올려 계산합니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursInvalid', '예상 소요 시간은 0보다 크고 799,999.2 이하인 숫자로, 소수 30자리까지 입력해 주세요.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursLegacy', '기존 예상 공수 {md} MD (시간 정보 없음). 비워 두면 그대로 유지됩니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursPreview', '≈ {md} MD', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursPreviewFailed', 'MD 미리보기 실패(저장은 가능)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.form.hoursPreviewLoading', 'MD 계산 중…', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.server.hoursOnly', '{hours}h', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('wbs.server.hoursWithMd', '{hours}h ({md} MD)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('task.server.fieldEstimatedHours', '예상 소요 시간', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (label_key) DO UPDATE
SET text_ko = EXCLUDED.text_ko,
    updated_at = CURRENT_TIMESTAMP
WHERE i18n_labels.text_ko IS DISTINCT FROM EXCLUDED.text_ko;

DELETE FROM i18n_labels
WHERE label_key IN ('wbs.form.effort', 'wbs.form.effortInvalid');
