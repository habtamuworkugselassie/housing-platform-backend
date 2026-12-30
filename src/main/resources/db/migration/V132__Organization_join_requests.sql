-- A request by a signed-in user to join an existing approved company (as a realtor, banker or
-- supplier). The company's own admin (a real-estate super agent, or the organization's primary
-- contact) approves or rejects it. Until it is approved the applicant is linked to the company for
-- reading only; approval activates the membership (full access). Every decision is kept, so the row
-- is its own audit trail; rows are not deleted with a decision.
CREATE TABLE IF NOT EXISTS organization_join_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    requested_role VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decided_by_user_id UUID,
    decided_at TIMESTAMP,
    decision_note TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_org_join_requests_org ON organization_join_requests (organization_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_org_join_requests_user ON organization_join_requests (user_id, status);
-- A user has at most one open request at a time.
CREATE UNIQUE INDEX IF NOT EXISTS ux_org_join_requests_one_pending ON organization_join_requests (user_id) WHERE status = 'PENDING';
