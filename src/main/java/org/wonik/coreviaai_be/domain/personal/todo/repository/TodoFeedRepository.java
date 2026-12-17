package org.wonik.coreviaai_be.domain.personal.todo.repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.wonik.coreviaai_be.domain.personal.todo.pagination.TodoCursor;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.TodoItem;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import lombok.RequiredArgsConstructor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;

/** One bounded UNION query; no per-item lookup, persistence, or asynchronous replication. */
@Repository
@RequiredArgsConstructor
public class TodoFeedRepository {
	private final NamedParameterJdbcTemplate jdbc;
	private static final String SQL = """
		select * from (
		 select todo_rows.*,
		   case when due_date = :today then 0
		        when due_date > :today and due_date <= :soon then 1
		        when due_date < :today then 2
		        when due_date is not null then 3 else 4 end as urgency,
		   coalesce(due_date, cast('9999-12-31' as date)) as due_sort
		 from (
		 select t.id, 'PERSONAL' as source, 0 as source_order, t.title, t.due_date, t.done, t.done_at,
		        cast(null as bigint) as project_id, cast(null as varchar(20)) as task_status,
		        cast(null as varchar(200)) as project_name,
		        cast(null as bigint) as deliverable_id,
		        cast(null as integer) as task_progress, cast(null as bigint) as task_version,
		        cast(null as boolean) as leaf_task, cast(null as bigint) as risk_snapshot_id,
		        cast(null as date) as risk_base_date, cast(null as timestamp with time zone) as risk_calculated_at,
		        cast(null as varchar(20)) as risk_rule_version, cast(null as varchar(30)) as delay_judgment
		 from personal_todos t where t.user_id = :userId and t.done = :done and t.deleted_at is null
		 union all
		 select w.id, 'TASK' as source, 1 as source_order, w.name as title, w.end_date as due_date,
		        false as done, cast(null as timestamp with time zone) as done_at, w.project_id, w.status as task_status,
		        p.name as project_name,
		        cast(null as bigint) as deliverable_id,
		        w.progress as task_progress, w.version as task_version,
		        not exists (select 1 from wbs_tasks c where c.parent_task_id = w.id) as leaf_task,
		        tr.snapshot_id as risk_snapshot_id, s.base_date as risk_base_date,
		        s.calculated_at as risk_calculated_at, s.rule_version as risk_rule_version, tr.delay_judgment
		 from wbs_tasks w join projects p on p.id = w.project_id
		 left join project_risk_latest l on l.project_id = w.project_id
		 left join risk_snapshot s on s.id = l.snapshot_id and s.project_id = w.project_id
		 left join task_risk_result tr on tr.snapshot_id = s.id and tr.task_id = w.id
		 where exists (select 1 from wbs_task_assignees wa where wa.task_id = w.id and wa.user_id = :userId)
		   and w.status <> :completed and :done = false
		   and :allowTasks = true
		   and p.status <> :cancelled and p.deleted_at is null
		   and exists (select 1 from project_features pf
		       where pf.project_id = p.id and pf.feature in (:taskFeatures))
		   and exists (select 1 from project_members m where m.project_id = w.project_id and m.user_id = :userId)
		   and (:ordinary = true or p.visibility = :company or exists
		       (select 1 from project_departments pd where pd.project_id = p.id and pd.department_id in (:scope)))
		 union all
		 select r.id, 'DELIVERABLE_APPROVAL' as source, 2 as source_order, d.title,
		        cast(null as date) as due_date, false as done,
		        cast(null as timestamp with time zone) as done_at, r.project_id,
		        cast(null as varchar(20)) as task_status, cast(null as varchar(200)) as project_name,
		        d.id as deliverable_id,
		        cast(null as integer), cast(null as bigint), cast(null as boolean), cast(null as bigint),
		        cast(null as date), cast(null as timestamp with time zone), cast(null as varchar(20)),
		        cast(null as varchar(30))
		 from deliverable_approval_requests r
		 join deliverables d on d.id = r.deliverable_id
		 where r.status = 'PENDING' and r.requester_user_id <> :userId and :done = false
		   and exists (
		     select 1 from project_members m
		     join project_member_actors a on a.project_member_id = m.id
		     where m.project_id = r.project_id and m.user_id = :userId and a.actor = r.approver_actor
		   )
		 ) todo_rows
		) ranked
		where (urgency, due_sort, source_order, id) > (:rank, :dueSort, :sourceOrder, :lastId)
		order by urgency, due_sort, source_order, id limit :fetchSize
		""";

	public List<TodoItem> findPage(final Long userId, final boolean done, final int size, final LocalDate today,
		final int dueSoonDays, final TodoCursor cursor, final boolean allowTasks, final boolean ordinary,
		final Set<Long> executiveScope) {
		final MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("userId", userId).addValue("done", done).addValue("completed", WbsTaskStatus.DONE.name())
			.addValue("cancelled", ProjectStatus.CANCELLED.name())
			.addValue("taskFeatures", Set.of(ProjectFeature.WBS.name(), ProjectFeature.KANBAN.name()))
			.addValue("allowTasks", allowTasks).addValue("ordinary", ordinary).addValue("company", ProjectVisibility.COMPANY.name())
			.addValue("scope", executiveScope.isEmpty() ? Set.of(-1L) : executiveScope)
			.addValue("today", today).addValue("soon", today.plusDays(dueSoonDays))
			.addValue("rank", cursor == null ? -1 : cursor.urgency())
			.addValue("dueSort", cursor == null ? today : cursor.dueSort())
			.addValue("sourceOrder", cursor == null ? 0 : cursor.sourceOrder())
			.addValue("lastId", cursor == null ? 0L : cursor.id()).addValue("fetchSize", size + 1);
		return jdbc.query(SQL, params, (rs, row) -> {
			final LocalDate dueDate = rs.getObject("due_date", LocalDate.class);
			final OffsetDateTime doneAt = rs.getObject("done_at", OffsetDateTime.class);
			final Boolean leafTask = rs.getObject("leaf_task", Boolean.class);
			final Long snapshotId = rs.getObject("risk_snapshot_id", Long.class);
			final TodoItem.TaskRisk risk = Boolean.TRUE.equals(leafTask) && snapshotId != null
				? new TodoItem.TaskRisk(snapshotId, rs.getObject("risk_base_date", LocalDate.class),
					rs.getObject("risk_calculated_at", OffsetDateTime.class).toInstant(),
					rs.getString("risk_rule_version"), DelayJudgment.valueOf(rs.getString("delay_judgment")))
				: null;
			return new TodoItem(rs.getLong("id"), rs.getString("source"), rs.getString("title"), dueDate,
				rs.getBoolean("done"), doneAt == null ? null : doneAt.toInstant(),
				rs.getObject("project_id", Long.class), rs.getString("task_status"), rs.getString("project_name"), rs.getInt("urgency"),
				!rs.getBoolean("done") && dueDate != null && dueDate.isBefore(today),
				rs.getObject("deliverable_id", Long.class), rs.getObject("task_progress", Integer.class),
				rs.getObject("task_version", Long.class), leafTask, risk);
		});
	}
}
