-- Reports of content that should not be on the platform (a review, a live broadcast, a listing, a
-- company), sent from the app or the website and followed up by an admin.
CREATE TABLE content_reports (
    id UUID PRIMARY KEY,
    target_type VARCHAR(32) NOT NULL,
    target_id VARCHAR(200) NOT NULL,
    target_title VARCHAR(500),
    reason VARCHAR(32) NOT NULL,
    details TEXT,
    reporter_user_id UUID,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    resolved_by UUID,
    resolved_at TIMESTAMP,
    resolution_note TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT
);
CREATE INDEX ix_content_reports_status_created ON content_reports (status, created_at DESC);
