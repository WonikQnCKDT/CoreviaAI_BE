CREATE TABLE operational_risk_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    bottleneck_wip_threshold INTEGER NOT NULL CHECK (bottleneck_wip_threshold BETWEEN 1 AND 1000),
    workload_share_percent INTEGER NOT NULL CHECK (workload_share_percent BETWEEN 1 AND 100),
    inactive_project_days INTEGER NOT NULL CHECK (inactive_project_days BETWEEN 1 AND 3650),
    inactive_grace_days INTEGER NOT NULL CHECK (inactive_grace_days BETWEEN 0 AND 3650),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT REFERENCES users(id)
);

CREATE TABLE operational_risk_setting_histories (
    id BIGSERIAL PRIMARY KEY,
    bottleneck_wip_threshold INTEGER NOT NULL,
    workload_share_percent INTEGER NOT NULL,
    inactive_project_days INTEGER NOT NULL,
    inactive_grace_days INTEGER NOT NULL,
    reason VARCHAR(200) NOT NULL,
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    changed_by BIGINT NOT NULL REFERENCES users(id)
);

INSERT INTO operational_risk_settings (id, bottleneck_wip_threshold, workload_share_percent, inactive_project_days, inactive_grace_days)
VALUES (1, 4, 40, 90, 30);
