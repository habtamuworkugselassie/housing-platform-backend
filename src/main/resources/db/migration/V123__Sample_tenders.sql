-- A sample tender (posted by "Add sample data" to show how tenders look) is marked, so that it
-- never sends an email to the real companies it would invite. Those already there are known by
-- the reference the sample data gives them.
ALTER TABLE tenders ADD COLUMN IF NOT EXISTS sample BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE tenders SET sample = TRUE WHERE reference LIKE 'TND-%-SMP%';
