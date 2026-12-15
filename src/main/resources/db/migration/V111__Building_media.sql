-- Pictures and videos of a building (its own, not those of its units). Same table and rules as
-- the media of properties, listings and tenders: deleted with the building.
ALTER TABLE media_attachments ADD COLUMN IF NOT EXISTS building_id UUID REFERENCES buildings(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS idx_media_attachments_building ON media_attachments(building_id);

ALTER TABLE media_attachments DROP CONSTRAINT IF EXISTS chk_media_entity;
ALTER TABLE media_attachments ADD CONSTRAINT chk_media_entity CHECK (
    (CASE WHEN property_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN organization_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN user_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN listing_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN tender_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN building_id IS NOT NULL THEN 1 ELSE 0 END) = 1
);
