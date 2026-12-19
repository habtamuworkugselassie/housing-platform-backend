-- The company's registered name is Dream Team Trading PLC (not "Dream Teams"). V34 seeded the
-- organization and V63/V64 wrote the name with an "s"; this puts the registered name everywhere
-- it is stored.
--
-- The organization's slug is left alone, so its published address keeps working.
-- A signed agreement's `content` and `content_hash` are left alone too: the signed text is the
-- legal record and its fingerprint must keep verifying. Only the display name changes.
UPDATE organizations
SET name = 'Dream Team Trading PLC',
    description = REPLACE(description, 'Dream Teams Trading PLC', 'Dream Team Trading PLC'),
    updated_at = CURRENT_TIMESTAMP
WHERE name = 'Dream Teams Trading PLC';

UPDATE organizations
SET description = REPLACE(description, 'Dream Teams Trading PLC', 'Dream Team Trading PLC')
WHERE description LIKE '%Dream Teams Trading PLC%';

UPDATE purchase_agreements
SET provider_name = 'Dream Team Trading PLC'
WHERE provider_name = 'Dream Teams Trading PLC';

UPDATE sponsorships
SET notes = REPLACE(notes, 'Dream Teams Trading PLC', 'Dream Team Trading PLC'),
    updated_at = CURRENT_TIMESTAMP
WHERE notes LIKE '%Dream Teams Trading PLC%';

UPDATE sponsorship_reservation
SET company = 'Dream Team Trading PLC'
WHERE company = 'Dream Teams Trading PLC';
