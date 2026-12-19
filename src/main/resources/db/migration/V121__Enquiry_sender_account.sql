-- The account that sent an enquiry, when the sender was signed in. An enquiry needs no account, so
-- it is empty for a visitor. With it a buyer finds the enquiries they sent again.
ALTER TABLE listing_enquiry ADD COLUMN IF NOT EXISTS user_id UUID;
CREATE INDEX IF NOT EXISTS idx_listing_enquiry_user ON listing_enquiry (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_listing_enquiry_org ON listing_enquiry (organization_id, created_at DESC);
