-- An organization could never cancel (or be rejected for) the same package twice: the old
-- constraint made (organization, package, status) unique for every status, so a second
-- CANCELLED or REJECTED row failed. Only live applications must be unique.
ALTER TABLE sponsorship_applications DROP CONSTRAINT IF EXISTS unique_org_sponsorship_active;
CREATE UNIQUE INDEX IF NOT EXISTS unique_org_sponsorship_live
    ON sponsorship_applications (organization_id, sponsorship_id, status)
    WHERE status IN ('PENDING', 'APPROVED');
