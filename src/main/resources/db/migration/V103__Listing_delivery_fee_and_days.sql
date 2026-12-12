-- What a seller charges to deliver and how long delivery takes once the goods leave the
-- store. Both are optional: NULL means "quoted per order", which is what every listing
-- said before. A fee of 0 means free delivery. Product pages publish them as the offer's
-- shipping rate and transit time only when the seller has stated them.
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS delivery_fee NUMERIC(19, 2);
ALTER TABLE market_listings ADD COLUMN IF NOT EXISTS delivery_days INTEGER;
