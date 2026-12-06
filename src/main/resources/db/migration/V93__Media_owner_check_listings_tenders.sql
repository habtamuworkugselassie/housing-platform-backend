-- Listing images (V90) and tender documents (V92) are media attachments too; the owner check
-- from V36 only knew properties, organizations and users and rejected them on Postgres.
ALTER TABLE media_attachments DROP CONSTRAINT IF EXISTS chk_media_entity;
ALTER TABLE media_attachments ADD CONSTRAINT chk_media_entity CHECK (
    (CASE WHEN property_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN organization_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN user_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN listing_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN tender_id IS NOT NULL THEN 1 ELSE 0 END) = 1
);
