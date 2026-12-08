INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('screen.project.inactivity.archived', '보관된 프로젝트입니다. 복원 전까지 읽기 전용입니다.', 'This project is archived and read-only until restored.', '此專案已封存，還原前為唯讀。', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.project.inactivity.approachingArchive', '프로젝트가 비활동 상태입니다. 계속 사용할 경우 사용 유지 처리를 해 주세요.', 'This project is inactive. Keep it active if you still need it.', '此專案目前未活動。如需繼續使用，請選擇保持使用。', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.project.inactivity.keepActive', '사용 유지', 'Keep active', '保持使用', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.project.inactivity.restore', '프로젝트 복원', 'Restore project', '還原專案', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('screen.project.inactivity.updateFailed', '프로젝트 상태를 변경하지 못했습니다.', 'Could not update the project state.', '無法更新專案狀態。', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('notification.project.inactive.warning', '프로젝트가 비활동 상태입니다. 유예 기간 내 사용 유지를 처리해 주세요.', 'This project is inactive. Keep it active during the grace period if needed.', '此專案目前未活動。如需繼續使用，請於寬限期間內保持使用。', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('notification.project.inactive.preDelete', '보관된 프로젝트가 {daysRemaining}일 후 삭제 예정입니다.', 'This archived project is scheduled for deletion in {daysRemaining} days.', '此封存專案預計於 {daysRemaining} 天後刪除。', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (label_key) DO NOTHING;
