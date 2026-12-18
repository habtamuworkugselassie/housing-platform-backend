-- A viewer's report that a live broadcast or its replay is objectionable. Admins review the open
-- ones and end the broadcast or dismiss the report.

CREATE TABLE IF NOT EXISTS live_broadcast_report (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    broadcast_id UUID NOT NULL,
    reason VARCHAR(32) NOT NULL,
    details VARCHAR(1000),
    reporter_user_id UUID,
    reporter_ip VARCHAR(64),
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    resolved_by UUID,
    resolved_at TIMESTAMP,
    resolution_note VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_live_report_broadcast FOREIGN KEY (broadcast_id)
        REFERENCES live_broadcast(id) ON DELETE CASCADE
);

CREATE INDEX idx_live_report_broadcast_status ON live_broadcast_report(broadcast_id, status);
CREATE INDEX idx_live_report_status_created ON live_broadcast_report(status, created_at);
