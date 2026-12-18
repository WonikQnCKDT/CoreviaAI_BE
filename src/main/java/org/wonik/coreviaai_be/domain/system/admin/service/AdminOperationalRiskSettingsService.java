package org.wonik.coreviaai_be.domain.system.admin.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.admin.dto.request.UpdateOperationalRiskSettingsRequest;
import org.wonik.coreviaai_be.domain.management.risk.service.OperationalRiskSettings;
import org.wonik.coreviaai_be.domain.management.risk.service.OperationalRiskSettingsProvider;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminOperationalRiskSettingsService implements OperationalRiskSettingsProvider {
	private final JdbcTemplate jdbc;
	private final AuditLogger auditLogger;

	@Transactional(readOnly = true)
	public OperationalRiskSettings get() {
		return jdbc.queryForObject("SELECT bottleneck_wip_threshold, workload_share_percent, inactive_project_days, inactive_grace_days, updated_at, updated_by FROM operational_risk_settings WHERE id=1", this::mapSettings);
	}

	@Override
	public OperationalRiskSettings current() { return get(); }

	/** Stable cross-feature accessor for SCRUM-184 project lifecycle policy. */
	@Transactional(readOnly = true)
	public OperationalRiskSettings getLifecycleThresholds() { return get(); }

	@Transactional
	public OperationalRiskSettings update(final AuditActor actor, final UpdateOperationalRiskSettingsRequest request) {
		final OperationalRiskSettings before = jdbc.queryForObject("SELECT bottleneck_wip_threshold, workload_share_percent, inactive_project_days, inactive_grace_days, updated_at, updated_by FROM operational_risk_settings WHERE id=1 FOR UPDATE", this::mapSettings);
		if (before.bottleneckWipThreshold() == request.bottleneckWipThreshold()
			&& before.workloadSharePercent() == request.workloadSharePercent()
			&& before.inactiveProjectDays() == request.inactiveProjectDays()
			&& before.inactiveGraceDays() == request.inactiveGraceDays()) return before;
		jdbc.update("UPDATE operational_risk_settings SET bottleneck_wip_threshold=?, workload_share_percent=?, inactive_project_days=?, inactive_grace_days=?, updated_at=CURRENT_TIMESTAMP, updated_by=? WHERE id=1",
			request.bottleneckWipThreshold(), request.workloadSharePercent(), request.inactiveProjectDays(), request.inactiveGraceDays(), actor.userId());
		jdbc.update("INSERT INTO operational_risk_setting_histories (bottleneck_wip_threshold, workload_share_percent, inactive_project_days, inactive_grace_days, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?)",
			request.bottleneckWipThreshold(), request.workloadSharePercent(), request.inactiveProjectDays(), request.inactiveGraceDays(), request.reason().trim(), actor.userId());
		auditLogger.record(actor, AuditAction.OPERATIONAL_RISK_SETTINGS_CHANGED, AuditTargetType.OPERATIONAL_SETTINGS, 1L,
			AuditChanges.create().change("bottleneckWipThreshold", before.bottleneckWipThreshold(), request.bottleneckWipThreshold())
				.change("workloadSharePercent", before.workloadSharePercent(), request.workloadSharePercent())
				.change("inactiveProjectDays", before.inactiveProjectDays(), request.inactiveProjectDays())
				.change("inactiveGraceDays", before.inactiveGraceDays(), request.inactiveGraceDays()).value("reason", request.reason().trim()));
		return get();
	}

	@Transactional(readOnly = true)
	public List<History> history() {
		return jdbc.query("SELECT id, bottleneck_wip_threshold, workload_share_percent, inactive_project_days, inactive_grace_days, reason, changed_at, changed_by FROM operational_risk_setting_histories ORDER BY id DESC LIMIT 100",
			(rs, row) -> new History(rs.getLong("id"), rs.getInt("bottleneck_wip_threshold"), rs.getInt("workload_share_percent"), rs.getInt("inactive_project_days"), rs.getInt("inactive_grace_days"), rs.getString("reason"), rs.getTimestamp("changed_at").toInstant(), rs.getLong("changed_by")));
	}

	private OperationalRiskSettings mapSettings(final ResultSet rs, final int row) throws SQLException {
		final long by = rs.getLong("updated_by");
		final boolean actorMissing = rs.wasNull();
		return new OperationalRiskSettings(rs.getInt("bottleneck_wip_threshold"), rs.getInt("workload_share_percent"), rs.getInt("inactive_project_days"), rs.getInt("inactive_grace_days"), rs.getTimestamp("updated_at").toInstant(), actorMissing ? null : by);
	}

	public record History(long id, int bottleneckWipThreshold, int workloadSharePercent, int inactiveProjectDays, int inactiveGraceDays, String reason, java.time.Instant changedAt, long changedBy) { }
}
