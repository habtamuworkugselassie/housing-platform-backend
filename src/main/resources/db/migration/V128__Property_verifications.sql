-- A verification case for a property: what the seller states about the parcel and its owner, the
-- documents it rests on (the existing property_documents), and every step of its review.
CREATE TABLE IF NOT EXISTS property_verifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    property_id UUID NOT NULL REFERENCES properties(id) ON DELETE CASCADE,
    jurisdiction_code VARCHAR(80),
    sub_city VARCHAR(120),
    woreda VARCHAR(60),
    house_number VARCHAR(60),
    parcel_upic VARCHAR(120),
    parcel_key VARCHAR(120),
    unit_number VARCHAR(60),
    title_deed_ref VARCHAR(120),
    owner_name VARCHAR(255),
    owner_fayda_number VARCHAR(40),
    listed_by_representative BOOLEAN NOT NULL DEFAULT FALSE,
    method VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    provider_code VARCHAR(60),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    confidence_level VARCHAR(20),
    is_manual_override BOOLEAN NOT NULL DEFAULT FALSE,
    override_reason TEXT,
    owner_match BOOLEAN,
    parcel_match BOOLEAN,
    encumbrance_checked BOOLEAN,
    poa_valid BOOLEAN,
    duplicate_parcel BOOLEAN NOT NULL DEFAULT FALSE,
    submitted_by_user_id UUID,
    submitted_at TIMESTAMP,
    verified_by_user_id UUID,
    verified_at TIMESTAMP,
    expires_at TIMESTAMP,
    rejection_reason TEXT,
    info_request TEXT,
    internal_notes TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_property_verifications_property ON property_verifications (property_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_property_verifications_status ON property_verifications (status, submitted_at);
-- The same parcel and unit on two listings is how double selling shows.
CREATE INDEX IF NOT EXISTS idx_property_verifications_parcel ON property_verifications (jurisdiction_code, parcel_key, unit_number);
CREATE INDEX IF NOT EXISTS idx_property_verifications_expiry ON property_verifications (expires_at) WHERE status = 'VERIFIED';

-- The documents a case rests on, with the fingerprint each file had when the case was submitted.
CREATE TABLE IF NOT EXISTS property_verification_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    verification_id UUID NOT NULL REFERENCES property_verifications(id) ON DELETE CASCADE,
    property_document_id UUID NOT NULL REFERENCES property_documents(id) ON DELETE CASCADE,
    doc_type VARCHAR(50),
    sha256_hash VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ux_property_verification_document UNIQUE (verification_id, property_document_id)
);

-- Every change of a case's state: written once, never changed.
CREATE TABLE IF NOT EXISTS property_verification_audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    verification_id UUID NOT NULL REFERENCES property_verifications(id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    actor_id UUID,
    actor_role VARCHAR(40),
    provider_payload_ref VARCHAR(255),
    notes TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_property_verification_audit ON property_verification_audit_logs (verification_id, created_at);

-- What the public page shows beside the badge, kept on the property so a list needs no second read.
ALTER TABLE properties ADD COLUMN IF NOT EXISTS verified_at TIMESTAMP;
ALTER TABLE properties ADD COLUMN IF NOT EXISTS verification_expires_at TIMESTAMP;
