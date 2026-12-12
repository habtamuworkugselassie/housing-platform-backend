-- Sign-in by phone compares against users.phone_number, which older accounts hold as typed:
-- 09…, 9…, 2519… or +25109… (a form that prefixed the country code to "09…"). Rewrite those
-- Ethiopian mobile numbers to E.164 (+2519… / +2517…) so every form a person types finds the
-- account. A row is left untouched when another account already holds the normalised number,
-- and numbers that are not recognisably Ethiopian mobile numbers are not changed.
WITH cleaned AS (
    SELECT id, regexp_replace(phone_number, '[\s\-().]', '', 'g') AS digits
    FROM users
    WHERE phone_number IS NOT NULL
),
normalised AS (
    SELECT id, '+251' || substring(digits FROM '([79][0-9]{8})$') AS e164
    FROM cleaned
    WHERE digits ~ '^(\+?2510?|0)?[79][0-9]{8}$'
),
safe AS (
    -- One winner per number, so two legacy rows for the same phone cannot both be rewritten.
    SELECT DISTINCT ON (e164) id, e164
    FROM normalised
    ORDER BY e164, id
)
UPDATE users u
SET phone_number = s.e164
FROM safe s
WHERE u.id = s.id
  AND u.phone_number IS DISTINCT FROM s.e164
  AND NOT EXISTS (SELECT 1 FROM users o WHERE o.phone_number = s.e164 AND o.id <> u.id);
