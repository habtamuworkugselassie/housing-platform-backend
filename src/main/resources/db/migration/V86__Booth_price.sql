-- Each booth carries a price so the booths chosen for a package can never be worth more than the
-- package itself. Defaults by type (admins edit per booth on the floor plan).
ALTER TABLE booth ADD COLUMN IF NOT EXISTS price_etb NUMERIC(14, 2) NOT NULL DEFAULT 250000;
UPDATE booth SET price_etb = CASE booth_type
    WHEN 'PREMIUM' THEN 450000
    WHEN 'CORNER' THEN 300000
    ELSE 250000 END;
