-- What failed on a phone, sent by the app while an admin has debugging switched on
-- (site_settings APP_DEBUG_MODE). Read under Settings in the admin portal; old rows are removed.
CREATE TABLE IF NOT EXISTS app_failure (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at TIMESTAMP NOT NULL,
    kind VARCHAR(32) NOT NULL,
    method VARCHAR(8),
    path VARCHAR(512),
    status INTEGER,
    duration_ms INTEGER,
    message TEXT,
    detail TEXT,
    app_version VARCHAR(64),
    app_build VARCHAR(32),
    platform VARCHAR(32),
    os_version VARCHAR(255),
    language VARCHAR(16),
    install_id VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_app_failure_occurred ON app_failure (occurred_at);
CREATE INDEX IF NOT EXISTS idx_app_failure_install ON app_failure (install_id);
