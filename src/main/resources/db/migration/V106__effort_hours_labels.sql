-- SCRUM-89 / NFR-20: keep translations and refresh only changed Korean labels.
-- Use the same conflict handling as V102 for H2 (PostgreSQL mode) and PostgreSQL.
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
ON CONFLICT DO NOTHING;

UPDATE i18n_labels SET text_ko = '예상 소요 시간 (h, 선택)', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hours' AND (text_ko IS NULL OR text_ko <> '예상 소요 시간 (h, 선택)');

UPDATE i18n_labels SET text_ko = '1MD = 8시간. MD는 서버가 시간 / 8을 소수 첫째 자리까지 올려 계산합니다.', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursHint' AND (text_ko IS NULL OR text_ko <> '1MD = 8시간. MD는 서버가 시간 / 8을 소수 첫째 자리까지 올려 계산합니다.');

UPDATE i18n_labels SET text_ko = '예상 소요 시간은 0보다 크고 799,999.2 이하인 숫자로, 소수 30자리까지 입력해 주세요.', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursInvalid' AND (text_ko IS NULL OR text_ko <> '예상 소요 시간은 0보다 크고 799,999.2 이하인 숫자로, 소수 30자리까지 입력해 주세요.');

UPDATE i18n_labels SET text_ko = '기존 예상 공수 {md} MD (시간 정보 없음). 비워 두면 그대로 유지됩니다.', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursLegacy' AND (text_ko IS NULL OR text_ko <> '기존 예상 공수 {md} MD (시간 정보 없음). 비워 두면 그대로 유지됩니다.');

UPDATE i18n_labels SET text_ko = '≈ {md} MD', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursPreview' AND (text_ko IS NULL OR text_ko <> '≈ {md} MD');

UPDATE i18n_labels SET text_ko = 'MD 미리보기 실패(저장은 가능)', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursPreviewFailed' AND (text_ko IS NULL OR text_ko <> 'MD 미리보기 실패(저장은 가능)');

UPDATE i18n_labels SET text_ko = 'MD 계산 중…', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.form.hoursPreviewLoading' AND (text_ko IS NULL OR text_ko <> 'MD 계산 중…');

UPDATE i18n_labels SET text_ko = '{hours}h', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.server.hoursOnly' AND (text_ko IS NULL OR text_ko <> '{hours}h');

UPDATE i18n_labels SET text_ko = '{hours}h ({md} MD)', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'wbs.server.hoursWithMd' AND (text_ko IS NULL OR text_ko <> '{hours}h ({md} MD)');

UPDATE i18n_labels SET text_ko = '예상 소요 시간', updated_at = CURRENT_TIMESTAMP
WHERE label_key = 'task.server.fieldEstimatedHours' AND (text_ko IS NULL OR text_ko <> '예상 소요 시간');

DELETE FROM i18n_labels
WHERE label_key IN ('wbs.form.effort', 'wbs.form.effortInvalid');
