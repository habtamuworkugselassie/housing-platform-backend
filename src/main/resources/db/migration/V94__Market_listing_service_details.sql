-- Professional service listings (architects, engineers, consultants) describe the engagement
-- and attach sample designs and drawings; those documents are media attachments of kind DOCUMENT.
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS scope_of_work TEXT;
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS deliverables TEXT;
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS professional_licence VARCHAR(100);
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS years_experience INTEGER;
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS portfolio_url VARCHAR(500);
