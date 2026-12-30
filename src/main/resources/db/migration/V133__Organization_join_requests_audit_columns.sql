-- V132 created organization_join_requests without the audit columns every BaseAuditEntity maps, so
-- production's schema validation refused to start (tests run on H2 with ddl-auto and missed it).
ALTER TABLE organization_join_requests ADD COLUMN IF NOT EXISTS created_by VARCHAR(255);
ALTER TABLE organization_join_requests ADD COLUMN IF NOT EXISTS updated_by VARCHAR(255);
