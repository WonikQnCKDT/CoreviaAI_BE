package org.wonik.coreviaai_be.domain.project.service;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.global.storage.FileStorage;

import lombok.RequiredArgsConstructor;

/** Removes project-owned business data while retaining append-only security and notification logs. */
@Service
@RequiredArgsConstructor
public class ProjectDataPurgeService {
	private final JdbcTemplate jdbc;
	private final FileStorage fileStorage;

	@Transactional
	public void purge(final Long projectId) {
		final List<String> fileKeys = jdbc.query(
			"select file_path from files where project_id = ? or folder_id in (select id from file_folders where project_id = ?)",
			(rs, row) -> rs.getString(1), projectId, projectId);
		fileKeys.forEach(fileStorage::delete);

		// Board attachments reference project files, so remove them before files.
		jdbc.update("delete from board_post_attachments where post_id in (select id from board_posts where project_id = ?)", projectId);
		jdbc.update("delete from board_posts where project_id = ?", projectId);

		// Operational notification history is retained for FR-ADM-04; sever only its project FK.
		jdbc.update("update notifications set project_id = null where project_id = ?", projectId);

		jdbc.update("delete from deliverable_approval_histories where request_id in (select id from deliverable_approval_requests where project_id = ?)", projectId);
		jdbc.update("delete from deliverable_approval_requests where project_id = ?", projectId);
		jdbc.update("delete from deliverable_versions where deliverable_id in (select id from deliverables where project_id = ?)", projectId);
		jdbc.update("delete from deliverables where project_id = ?", projectId);

		jdbc.update("delete from files where project_id = ? or folder_id in (select id from file_folders where project_id = ?)", projectId, projectId);
		deleteFolderLeaves("file_folders", projectId);

		final String noteIds = "select n.id from notes n join note_folders f on f.id = n.folder_id where f.project_id = ?";
		jdbc.update("delete from knowledge_hub_registrations where note_id in (" + noteIds + ")", projectId);
		jdbc.update("delete from note_shares where note_id in (" + noteIds + ")", projectId);
		jdbc.update("delete from note_links where note_id in (" + noteIds + ")", projectId);
		jdbc.update("delete from note_versions where note_id in (" + noteIds + ")", projectId);
		jdbc.update("delete from notes where folder_id in (select id from note_folders where project_id = ?)", projectId);
		deleteFolderLeaves("note_folders", projectId);
		jdbc.update("delete from note_templates where project_id = ?", projectId);

		jdbc.update("delete from meeting_create_requests where project_id = ?", projectId);
		final String meetingIds = "select id from meetings where project_id = ?";
		final String taskIds = "select id from wbs_tasks where project_id = ?";
		jdbc.update("delete from action_items where meeting_id in (" + meetingIds + ") or task_id in (" + taskIds + ")", projectId, projectId);
		jdbc.update("delete from meeting_attendees where meeting_id in (" + meetingIds + ")", projectId);
		jdbc.update("delete from meeting_decisions where meeting_id in (" + meetingIds + ")", projectId);
		jdbc.update("delete from meetings where project_id = ?", projectId);

		jdbc.update("delete from worklog_tasks where worklog_id in (select id from worklogs where project_id = ?) or task_id in (" + taskIds + ")", projectId, projectId);
		jdbc.update("delete from milestone_tasks where milestone_id in (select id from milestones where project_id = ?) or task_id in (" + taskIds + ")", projectId, projectId);
		jdbc.update("delete from issue_status_histories where issue_id in (select id from issues where project_id = ?)", projectId);
		jdbc.update("delete from issues where project_id = ?", projectId);
		jdbc.update("delete from wbs_dependencies where project_id = ?", projectId);
		jdbc.update("delete from task_elaboration_drafts where project_id = ?", projectId);
		jdbc.update("delete from missing_task_findings where project_id = ?", projectId);
		jdbc.update("delete from task_mentions where comment_id in (select id from task_comments where task_id in (" + taskIds + "))", projectId);
		jdbc.update("delete from task_comments where task_id in (" + taskIds + ")", projectId);
		jdbc.update("delete from task_histories where task_id in (" + taskIds + ")", projectId);
		jdbc.update("delete from wbs_tasks where project_id = ? and parent_task_id is not null", projectId);
		jdbc.update("delete from wbs_tasks where project_id = ?", projectId);
		jdbc.update("delete from worklogs where project_id = ?", projectId);
		jdbc.update("delete from milestones where project_id = ?", projectId);
		jdbc.update("delete from risk_detections where project_id = ?", projectId);
		jdbc.update("delete from ai_drafts where project_id = ?", projectId);
		jdbc.update("delete from phase_gate_histories where phase_id in (select id from project_phases where project_id = ?)", projectId);
		jdbc.update("delete from project_phases where project_id = ?", projectId);
		jdbc.update("delete from board_columns where project_id = ?", projectId);
		jdbc.update("delete from project_member_actors where project_member_id in (select id from project_members where project_id = ?)", projectId);
		jdbc.update("delete from project_member_histories where project_id = ?", projectId);
		jdbc.update("delete from project_members where project_id = ?", projectId);
		jdbc.update("delete from project_action_permissions where project_id = ?", projectId);
		jdbc.update("delete from project_setting_histories where project_id = ?", projectId);
		jdbc.update("delete from project_features where project_id = ?", projectId);
		jdbc.update("delete from project_departments where project_id = ?", projectId);
		jdbc.update("delete from project_actors where project_id = ?", projectId);
		jdbc.update("delete from external_account_projects where project_id = ?", projectId);
	}

	private void deleteFolderLeaves(final String table, final Long projectId) {
		final String sql = "delete from " + table + " where id in (select f.id from " + table
			+ " f where f.project_id = ? and not exists (select 1 from " + table + " child where child.parent_id = f.id))";
		int deleted;
		do {
			deleted = jdbc.update(sql, projectId);
		} while (deleted > 0);
		final Integer remaining = jdbc.queryForObject("select count(*) from " + table + " where project_id = ?", Integer.class, projectId);
		if (remaining != null && remaining > 0) {
			throw new IllegalStateException("Project folder tree contains a cycle: " + table);
		}
	}
}
