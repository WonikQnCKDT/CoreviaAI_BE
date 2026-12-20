package org.wonik.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 테스트 사이에 데이터를 초기화한다. (압축된 컨텍스트 > 대화 메시지 > 채팅 세션 > 사용자 정보순)
 * 통합 테스트 사이에 공유 H2의 업무 데이터를 FK 역순으로 비운다.
 * 여러 테스트 클래스가 같은 스프링 컨텍스트(같은 DB)를 쓰므로, 한 클래스가 남긴 행이 다른 클래스의
 * 사용자·부서 삭제를 FK 위반으로 막지 않도록 테이블을 추가하면 여기에도 추가한다.
 */
@Component
@RequiredArgsConstructor
public class DatabaseCleaner {

	private final JdbcTemplate jdbcTemplate;

	public void clearAll() {
		// 챗봇 데이터는 FK 역순으로 삭제한다.
		jdbcTemplate.update("DELETE FROM indexing_outbox");
		jdbcTemplate.update("DELETE FROM chat_contexts");
		jdbcTemplate.update("DELETE FROM chat_messages");
		jdbcTemplate.update("DELETE FROM chat_sessions");

		jdbcTemplate.update("DELETE FROM action_items");
		jdbcTemplate.update("DELETE FROM meeting_decisions");
		jdbcTemplate.update("DELETE FROM meeting_attendees");
		jdbcTemplate.update("DELETE FROM meetings");
		// 노트는 폴더와 사용자를 참조하므로 노트·하위 폴더·폴더 순서로 지운다.
		// 지식 허브 등록은 버전 스냅샷을, 버전은 노트를 참조하므로 등록·버전·노트 순서로 지운다.
		jdbcTemplate.update("DELETE FROM knowledge_hub_registrations");
		jdbcTemplate.update("DELETE FROM note_versions");
		jdbcTemplate.update("DELETE FROM note_links");
		jdbcTemplate.update("DELETE FROM note_shares");
		jdbcTemplate.update("DELETE FROM project_note_reports");
		jdbcTemplate.update("DELETE FROM notes");
		jdbcTemplate.update("DELETE FROM note_folders WHERE parent_id IS NOT NULL");
		jdbcTemplate.update("DELETE FROM note_folders");
		jdbcTemplate.update("DELETE FROM personal_todos");
		jdbcTemplate.update("DELETE FROM personal_events");
		jdbcTemplate.update("DELETE FROM user_file_favorites");
		jdbcTemplate.update("DELETE FROM user_files");
		jdbcTemplate.update("DELETE FROM user_file_folders WHERE parent_id IS NOT NULL");
		jdbcTemplate.update("DELETE FROM user_file_folders");
		jdbcTemplate.update("DELETE FROM project_calendar_events");
		jdbcTemplate.update("DELETE FROM worklog_tasks");
		jdbcTemplate.update("DELETE FROM worklogs");
		jdbcTemplate.update("DELETE FROM risk_detections");
		jdbcTemplate.update("DELETE FROM risk_analysis_runs");
		// 재계산 스냅샷 계층은 프로젝트·스냅샷을 참조하므로 최신 포인터 → 인력·작업 결과 → 스냅샷 → 재계산 요청 순서로 지운다.
		jdbcTemplate.update("DELETE FROM project_risk_latest");
		jdbcTemplate.update("DELETE FROM person_load_result");
		jdbcTemplate.update("DELETE FROM task_risk_result");
        jdbcTemplate.update("DELETE FROM risk_scenario");
		jdbcTemplate.update("DELETE FROM risk_snapshot");
		jdbcTemplate.update("DELETE FROM recalc_request");
		jdbcTemplate.update("DELETE FROM ai_drafts");
		// 업무 이력은 운영에서 지우지 않는 기록이지만(append-only) 테스트 사이에는 비운다. task_id FK는 없고 actor_user_id만 users를 참조한다.
		jdbcTemplate.update("DELETE FROM task_elaboration_drafts");
		jdbcTemplate.update("DELETE FROM missing_task_findings");
		jdbcTemplate.update("DELETE FROM task_mentions");
		jdbcTemplate.update("DELETE FROM task_comments");
		jdbcTemplate.update("DELETE FROM task_histories");
		jdbcTemplate.update("DELETE FROM milestone_tasks");
		jdbcTemplate.update("DELETE FROM milestones");
		jdbcTemplate.update("DELETE FROM issue_status_histories");
		jdbcTemplate.update("DELETE FROM issues");
		jdbcTemplate.update("DELETE FROM wbs_dependencies");
		// 하위작업이 상위 작업을 참조하므로 하위작업을 먼저 지운다.
		jdbcTemplate.update("DELETE FROM wbs_tasks WHERE parent_task_id IS NOT NULL");
		jdbcTemplate.update("DELETE FROM wbs_tasks");
		// 칸반 컬럼은 작업(board_column_id)이 참조하므로 작업 다음에 지운다.
		jdbcTemplate.update("DELETE FROM board_columns");
		jdbcTemplate.update("DELETE FROM project_setting_histories");
		jdbcTemplate.update("DELETE FROM project_member_histories");
		// 산출물 버전은 파일을, 산출물은 단계를 참조하므로 파일·단계보다 먼저 지운다.
		jdbcTemplate.update("DELETE FROM deliverable_approval_histories");
		jdbcTemplate.update("DELETE FROM deliverable_approval_requests");
		jdbcTemplate.update("DELETE FROM deliverable_versions");
		jdbcTemplate.update("DELETE FROM deliverables");
		// 게이트 이력은 단계를 참조하므로 단계보다 먼저 지운다.
		jdbcTemplate.update("DELETE FROM phase_gate_histories");
		jdbcTemplate.update("DELETE FROM project_phases");
		jdbcTemplate.update("DELETE FROM project_member_actors");
		jdbcTemplate.update("DELETE FROM project_members");
		jdbcTemplate.update("DELETE FROM project_actors");
		jdbcTemplate.update("DELETE FROM project_departments");
		jdbcTemplate.update("DELETE FROM project_features");
		jdbcTemplate.update("DELETE FROM project_action_permissions");
		// 게시글 첨부는 프로젝트 파일을 참조하므로 파일보다 먼저 지운다.
		jdbcTemplate.update("DELETE FROM board_post_attachments");
		jdbcTemplate.update("DELETE FROM board_posts");
		jdbcTemplate.update("DELETE FROM file_favorites");
		jdbcTemplate.update("DELETE FROM files");
		jdbcTemplate.update("DELETE FROM file_folders");
		jdbcTemplate.update("DELETE FROM notifications");
		// 노트 템플릿은 사용자·프로젝트를 참조하므로 그 전에 지운다. 시드 기본 템플릿(created_by NULL)은 남긴다.
		jdbcTemplate.update("DELETE FROM note_templates WHERE created_by IS NOT NULL");
		jdbcTemplate.update("DELETE FROM projects");
		// project_templates는 V25 시드다. 테스트가 기본값을 바꾸면 그 테스트가 원래 값으로 되돌린다.
		jdbcTemplate.update("DELETE FROM audit_logs");
		jdbcTemplate.update("DELETE FROM error_logs");
		jdbcTemplate.update("DELETE FROM login_history");
		jdbcTemplate.update("DELETE FROM operational_risk_setting_histories");
		jdbcTemplate.update("UPDATE operational_risk_settings SET bottleneck_wip_threshold = 4, workload_share_percent = 40, inactive_project_days = 90, inactive_grace_days = 30, updated_by = NULL WHERE id = 1");
		jdbcTemplate.update("DELETE FROM local_credentials");
		jdbcTemplate.update("DELETE FROM account_requests");
		jdbcTemplate.update("DELETE FROM user_additional_roles");
		// 멱등 응답은 users를 참조하므로 사용자 삭제 전에 지운다.
		jdbcTemplate.update("DELETE FROM idempotency_requests");
		jdbcTemplate.update("DELETE FROM users");
		// 부서는 상위 참조를 먼저 끊고 지운다.
		jdbcTemplate.update("UPDATE departments SET parent_id = NULL");
		jdbcTemplate.update("DELETE FROM departments");
		// 공통 코드는 V8 시드를 남기고, 테스트가 만든 TEST_ 그룹과 그 코드만 지운다(테스트는 시드 그룹을 바꾸지 않는다).
		jdbcTemplate.update("DELETE FROM codes WHERE group_id IN (SELECT id FROM code_groups WHERE group_code LIKE 'TEST\\_%')");
		jdbcTemplate.update("DELETE FROM code_groups WHERE group_code LIKE 'TEST\\_%'");
		// 다국어 라벨도 V9 시드를 남기고, 테스트가 만든 라벨(test. 키, TEST_ 코드 그룹의 코드 라벨)만 지운다.
		// 테스트는 시드 라벨의 문구를 바꾸지 않는다(바꾸면 다른 테스트의 기대값이 달라진다).
		jdbcTemplate.update("DELETE FROM menus WHERE menu_key LIKE 'test-%'");
		jdbcTemplate.update("DELETE FROM i18n_labels WHERE label_key LIKE 'test.%' OR label_key LIKE 'code.TEST\\_%'"
			+ " OR label_key LIKE 'codeGroup.TEST\\_%'");
	}
}
