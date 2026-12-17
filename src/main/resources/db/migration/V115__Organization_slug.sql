-- The name in a company's public address: /directory/<category>/<slug>.
-- Same rule as PublicPaths.slugify: lower-case latin letters and digits joined by hyphens,
-- "company" when the name has none. A second company with the same name gets the start of its
-- id appended, which cannot collide with another name.
ALTER TABLE organizations ADD COLUMN slug VARCHAR(100);

WITH base AS (
    SELECT id,
           COALESCE(NULLIF(trim(both '-' from left(trim(both '-' from
               regexp_replace(lower(name), '[^a-z0-9]+', '-', 'g')), 80)), ''), 'company') AS b,
           created_at
    FROM organizations
), ranked AS (
    SELECT id, b, row_number() OVER (PARTITION BY b ORDER BY created_at, id) AS n FROM base
)
UPDATE organizations o
SET slug = CASE WHEN r.n = 1 THEN r.b ELSE r.b || '-' || left(o.id::text, 8) END
FROM ranked r
WHERE r.id = o.id;

CREATE UNIQUE INDEX ux_organizations_slug ON organizations (slug);
