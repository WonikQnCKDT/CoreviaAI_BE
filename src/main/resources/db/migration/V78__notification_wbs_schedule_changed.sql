-- FR-NTF-01 WBS 일정 변경 알림(SCRUM-124). 알림 종류 CHECK 제약에 WBS_SCHEDULE_CHANGED를 추가하고 본문 키를 등록한다.
-- 기존 행에는 영향이 없다(허용 값을 넓힐 뿐이다). 되돌릴 때는 새 버전으로 제약을 다시 좁힌다(roll-forward).

ALTER TABLE notifications DROP CONSTRAINT ck_notifications_type;

ALTER TABLE notifications ADD CONSTRAINT ck_notifications_type CHECK (notification_type IN (
    'ASSIGNED', 'MENTIONED', 'STATUS_CHANGED', 'DUE_SOON',
    'APPROVAL_REQUESTED', 'MISSING_TASK', 'RISK_UP', 'PROJECT_INACTIVE',
    'WBS_SCHEDULE_CHANGED'
));

INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('notification.wbsScheduleChanged', '''{taskName}'' 업무의 일정이 변경되었습니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- 서버 알림 본문을 못 받았을 때 쓰는 대체 문구(FE notification.server.fallbackWbsScheduleChanged)
INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('notification.server.fallbackWbsScheduleChanged', '업무 일정이 바뀌었습니다.', NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
