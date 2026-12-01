-- Demonstration organizations (seeded by V22 plus the sample Exclusive sponsor) are labelled so
-- the public site shows them as sample data until real partners replace them.
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS sample BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE organizations SET sample = TRUE
 WHERE LOWER(name) IN ('ayat real estate', 'temer real estate', 'metropolitan real estate',
                       'ovid real estate', 'commercial bank of ethiopia');
