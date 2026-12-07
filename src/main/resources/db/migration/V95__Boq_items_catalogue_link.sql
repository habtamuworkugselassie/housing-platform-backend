-- A bill-of-quantities line can be priced from a marketplace listing. The listing is kept as a
-- loose reference (no cascade): a line outlives a listing that is later archived.
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS listing_id UUID;
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS category_id UUID;
CREATE INDEX IF NOT EXISTS idx_boq_items_listing ON boq_items(listing_id);
