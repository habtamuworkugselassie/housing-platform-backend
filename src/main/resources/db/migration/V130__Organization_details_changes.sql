-- What a company changed in its own registration details, kept so the admins who review it see
-- what was there before. Rows are written, never changed.
CREATE TABLE organization_details_changes (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    changed_fields VARCHAR(500) NOT NULL,
    previous_values TEXT,
    new_values TEXT,
    changed_by_user_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_org_details_changes_org ON organization_details_changes (organization_id, created_at DESC);
