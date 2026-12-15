-- The legacy properties.price column (prices moved to price_etb / price_usd in V11) is no longer
-- written by the application, but stayed NOT NULL: V11 meant to drop that and looked for a
-- constraint name Postgres never creates. Every new property therefore failed to insert
-- ("null value in column "price" ... violates not-null constraint"). The column is optional now;
-- chk_properties_price still requires a price in ETB or USD (the application stores ETB 1,
-- shown as "Price on request", when none is given).
ALTER TABLE properties ALTER COLUMN price DROP NOT NULL;
