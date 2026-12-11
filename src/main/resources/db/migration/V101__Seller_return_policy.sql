-- How a seller takes back goods bought through the marketplace. The default is "no returns",
-- which is also what the structured data on product pages says until a seller changes it.
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS return_policy VARCHAR(20) NOT NULL DEFAULT 'NOT_PERMITTED';
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS return_window_days INTEGER;
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS return_fees VARCHAR(20);
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS return_notes VARCHAR(500);
