-- A request to change the TIN of a company whose TIN is already relied on. The active TIN stays
-- until an admin approves; the row keeps who asked, what eTrade answered at the time (a snapshot)
-- and who decided, so it is its own audit trail. Rows are never deleted with a decision.
CREATE TABLE IF NOT EXISTS organization_tin_changes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    current_tin VARCHAR(255),
    requested_tin VARCHAR(20) NOT NULL,
    reason TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    etrade_outcome VARCHAR(20) NOT NULL DEFAULT 'UNAVAILABLE',
    etrade_business_name VARCHAR(500),
    etrade_name_matches BOOLEAN,
    etrade_license_active BOOLEAN,
    etrade_snapshot TEXT,
    etrade_checked_at TIMESTAMP,
    tin_used_by_other BOOLEAN NOT NULL DEFAULT FALSE,
    previous_tin_document VARCHAR(1000),
    requested_by_user_id UUID,
    reviewed_by_user_id UUID,
    reviewed_at TIMESTAMP,
    review_note TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_org_tin_changes_org ON organization_tin_changes (organization_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_org_tin_changes_status ON organization_tin_changes (status, created_at);
-- One open request per company.
CREATE UNIQUE INDEX IF NOT EXISTS ux_org_tin_changes_one_pending ON organization_tin_changes (organization_id) WHERE status = 'PENDING';
