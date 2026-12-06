-- Marketplace phase 3: developer tenders, auto-invitations, sealed bids with versions,
-- clarification questions, evaluation scores and award, bidder auto-invite preferences.

CREATE TABLE IF NOT EXISTS tenders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reference VARCHAR(30) NOT NULL,
    developer_org_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    created_by_user_id UUID,
    category_id UUID NOT NULL REFERENCES market_categories(id),
    title VARCHAR(255) NOT NULL,
    scope_en TEXT,
    scope_am TEXT,
    site_location VARCHAR(255),
    region VARCHAR(120),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    project_id UUID,
    budget_min NUMERIC(19, 2),
    budget_max NUMERIC(19, 2),
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    budget_visible BOOLEAN NOT NULL DEFAULT FALSE,
    eligible_org_types VARCHAR(500) NOT NULL DEFAULT 'CONTRACTOR',
    min_verification VARCHAR(10) NOT NULL DEFAULT 'HALF',
    required_documents VARCHAR(1000),
    visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    evaluation_method VARCHAR(20) NOT NULL DEFAULT 'LOWEST_PRICE',
    weight_price INTEGER NOT NULL DEFAULT 100,
    weight_experience INTEGER NOT NULL DEFAULT 0,
    weight_duration INTEGER NOT NULL DEFAULT 0,
    weight_quality INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    published_at TIMESTAMP,
    questions_deadline TIMESTAMP,
    submission_deadline TIMESTAMP,
    opening_at TIMESTAMP,
    expected_award_at DATE,
    opened_at TIMESTAMP,
    awarded_at TIMESTAMP,
    awarded_bid_id UUID,
    award_reason TEXT,
    cancel_reason VARCHAR(500),
    reminder_sent BOOLEAN NOT NULL DEFAULT FALSE,
    view_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_tenders_reference UNIQUE (reference)
);
CREATE INDEX IF NOT EXISTS idx_tenders_developer ON tenders(developer_org_id);
CREATE INDEX IF NOT EXISTS idx_tenders_status ON tenders(status, visibility);
CREATE INDEX IF NOT EXISTS idx_tenders_category ON tenders(category_id);

ALTER TABLE media_attachments ADD COLUMN IF NOT EXISTS tender_id UUID REFERENCES tenders(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS idx_media_attachments_tender ON media_attachments(tender_id);

CREATE TABLE IF NOT EXISTS tender_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_id UUID NOT NULL REFERENCES tenders(id) ON DELETE CASCADE,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    source VARCHAR(20) NOT NULL DEFAULT 'AUTO_MATCH',
    notified_at TIMESTAMP,
    viewed_at TIMESTAMP,
    declined_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_tender_invitation UNIQUE (tender_id, organization_id)
);
CREATE INDEX IF NOT EXISTS idx_tender_invitations_org ON tender_invitations(organization_id);

CREATE TABLE IF NOT EXISTS tender_bids (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_id UUID NOT NULL REFERENCES tenders(id) ON DELETE CASCADE,
    bidder_org_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    submitted_by_user_id UUID,
    submitted_at TIMESTAMP,
    version_no INTEGER NOT NULL DEFAULT 0,
    total_amount NUMERIC(19, 2),
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    vat_inclusive BOOLEAN NOT NULL DEFAULT TRUE,
    duration_days INTEGER,
    start_available_from DATE,
    validity_days INTEGER,
    methodology TEXT,
    team TEXT,
    references_text TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    score_price NUMERIC(6, 2),
    score_experience NUMERIC(6, 2),
    score_duration NUMERIC(6, 2),
    score_quality NUMERIC(6, 2),
    score_total NUMERIC(6, 2),
    evaluator_notes TEXT,
    withdrawn_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_tender_bid UNIQUE (tender_id, bidder_org_id)
);
CREATE INDEX IF NOT EXISTS idx_tender_bids_bidder ON tender_bids(bidder_org_id);

CREATE TABLE IF NOT EXISTS tender_bid_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bid_id UUID NOT NULL REFERENCES tender_bids(id) ON DELETE CASCADE,
    description VARCHAR(500) NOT NULL,
    unit VARCHAR(40),
    quantity NUMERIC(19, 3),
    unit_price NUMERIC(19, 2),
    line_total NUMERIC(19, 2),
    sort_order INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_tender_bid_items_bid ON tender_bid_items(bid_id);

CREATE TABLE IF NOT EXISTS tender_bid_versions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bid_id UUID NOT NULL REFERENCES tender_bids(id) ON DELETE CASCADE,
    version_no INTEGER NOT NULL,
    total_amount NUMERIC(19, 2),
    duration_days INTEGER,
    submitted_at TIMESTAMP NOT NULL,
    snapshot TEXT
);
CREATE INDEX IF NOT EXISTS idx_tender_bid_versions_bid ON tender_bid_versions(bid_id);

CREATE TABLE IF NOT EXISTS tender_questions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_id UUID NOT NULL REFERENCES tenders(id) ON DELETE CASCADE,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    asked_by_user_id UUID,
    question TEXT NOT NULL,
    answer TEXT,
    asked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    answered_at TIMESTAMP,
    published BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_tender_questions_tender ON tender_questions(tender_id);

CREATE TABLE IF NOT EXISTS tender_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tender_id UUID NOT NULL REFERENCES tenders(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    note VARCHAR(1000),
    actor_user_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_tender_history_tender ON tender_history(tender_id);

CREATE TABLE IF NOT EXISTS tender_bidder_prefs (
    organization_id UUID PRIMARY KEY REFERENCES organizations(id) ON DELETE CASCADE,
    auto_invite BOOLEAN NOT NULL DEFAULT TRUE,
    category_ids TEXT,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
