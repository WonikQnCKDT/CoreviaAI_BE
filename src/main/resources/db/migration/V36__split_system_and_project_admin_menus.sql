-- 메뉴(FR-ADM-08 보완, SCRUM-192).
--   시스템 관리(admin)와 프로젝트 관리(project-admin)를 나눈다.
--   화면 문구는 기존처럼 label_key의 다국어 라벨이고, 문구를 바꾸면 재배포 없이 반영된다.
--   변경 이력은 라벨 감사 로그(I18N_LABEL_CHANGED)에 남는다.
--   required_role이 SYSTEM_ADMIN인 메뉴는 시스템 관리자에게만 보인다.
--   상위 메뉴가 보이지 않으면 하위 메뉴도 보이지 않는다.
-- 기존 데이터 영향: 프로젝트 관리 라벨 1행과 메뉴 10행을 추가한다. 기존 메뉴 행은 바꾸지 않는다.
-- 되돌릴 때는 이 버전으로 추가한 메뉴와 라벨을 지우는 새 버전을 추가한다(roll-forward).

INSERT INTO i18n_labels (label_key, text_ko, text_en, text_zh_tw, created_at, updated_at) VALUES
    ('menu.nav.projectAdmin', '프로젝트 관리', 'Project administration', '專案管理', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at) VALUES
    (NULL, 'project-admin', 'menu.nav.projectAdmin', '/admin/projects', 12, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-users', 'menu.admin.users', '/admin/users', 5, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-departments', 'menu.admin.departments', '/admin/departments', 6, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-codes', 'menu.admin.codes', '/admin/codes', 7, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-labels', 'menu.admin.labels', '/admin/labels', 8, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-menus', 'menu.admin.menus', '/admin/menus', 9, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-account-requests', 'menu.admin.accountRequests', '/admin/account-requests', 10, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'admin-error-logs', 'menu.admin.errorLogs', '/admin/error-logs', 11, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'project-templates', 'menu.admin.templates', '/admin/project-templates', 13, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'project-admin';

INSERT INTO menus (parent_id, menu_key, label_key, url_path, sort_order, required_role, active, created_at, updated_at)
SELECT id, 'project-pm', 'menu.admin.pmReassign', '/admin/projects/pm', 14, 'SYSTEM_ADMIN', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM menus WHERE menu_key = 'project-admin';
