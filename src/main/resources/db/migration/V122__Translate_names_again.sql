-- Names of companies, buildings and brands are now written in the language's own letters, not left
-- in Latin ones. What the machine translated with a name left in Latin letters, kept unchanged, or
-- gave up on, goes back to it. The earlier wording stays on show until the new one is ready, and
-- what an admin typed is not touched.
UPDATE content_translation
SET status = 'PENDING', attempts = 0
WHERE origin = 'MACHINE'
  AND (status = 'FAILED' OR (status = 'DONE' AND translated_text ~ '[A-Za-z]{4,}'));
