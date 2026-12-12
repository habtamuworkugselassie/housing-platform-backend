-- A sponsorship application and the reservation it belongs to were only matched by organization
-- and package, and an application granted directly by an admin had no reservation at all, so the
-- company portal showed nothing for it. Give the application a real link, and let a reservation
-- say that nothing is owed on it because the package was granted.
ALTER TABLE sponsorship_applications
    ADD COLUMN IF NOT EXISTS reservation_id UUID REFERENCES sponsorship_reservation (id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_sponsorship_applications_reservation ON sponsorship_applications (reservation_id);

ALTER TABLE sponsorship_reservation ADD COLUMN IF NOT EXISTS complimentary BOOLEAN NOT NULL DEFAULT FALSE;

-- Link what already corresponds: a granted application to the paid reservation for the same
-- organization and package, a pending one to the reservation still in the pipeline. Cancelled
-- and rejected applications are history and stay unlinked. Granted applications that still have
-- no reservation get one from the application (ApplicationReservationService) on start-up.
UPDATE sponsorship_applications a
SET reservation_id = (SELECT r.id
                      FROM sponsorship_reservation r
                      WHERE r.organization_id = a.organization_id
                        AND r.sponsorship_id = a.sponsorship_id
                        AND ((a.status = 'APPROVED' AND r.status = 'PAID')
                          OR (a.status = 'PENDING' AND r.status NOT IN ('PAID', 'CANCELLED')))
                      ORDER BY r.created_at DESC
                      LIMIT 1)
WHERE a.reservation_id IS NULL
  AND a.status IN ('APPROVED', 'PENDING');
