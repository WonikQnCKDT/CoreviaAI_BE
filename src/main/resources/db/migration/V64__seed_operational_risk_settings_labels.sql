INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('screen.admin.adminRiskSettings.inactiveProjectDays', '프로젝트 비활동 기준(일)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.admin.adminRiskSettings.inactiveGraceDays', '보관 전 유예 기간(일)', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.admin.adminRiskSettings.currentOperationalValues', '다음 리스크 계산부터 적용되는 운영 기준입니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.admin.adminRiskSettings.operationalSettingsLoadFailed', '설정을 불러오지 못했습니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.admin.adminRiskSettings.operationalSettingsSaveFailed', '설정을 저장하지 못했습니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (label_key) DO NOTHING;
