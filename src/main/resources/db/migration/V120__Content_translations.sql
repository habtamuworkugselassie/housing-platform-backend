-- Amharic for text people typed in English (a listing's title, a property's description, an
-- address). The text itself is never changed: its translation is kept here, keyed by the hash of
-- the English, and put into what the public pages and the apps read when they ask for Amharic.
-- A row waits as PENDING until it is translated by machine; an admin can correct any of them.
CREATE TABLE IF NOT EXISTS content_translation (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    locale VARCHAR(8) NOT NULL,
    source_hash VARCHAR(64) NOT NULL,
    source_text TEXT NOT NULL,
    translated_text TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    origin VARCHAR(16) NOT NULL DEFAULT 'MACHINE',
    attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_content_translation UNIQUE (locale, source_hash)
);
CREATE INDEX IF NOT EXISTS idx_content_translation_status ON content_translation (status, created_at);

-- Place names that are on almost every record: these need no machine.
INSERT INTO content_translation (locale, source_hash, source_text, translated_text, status, origin)
SELECT 'am', encode(sha256(convert_to(v.en, 'UTF8')), 'hex'), v.en, v.am, 'DONE', 'ADMIN'
FROM (VALUES
    ('Addis Ababa', 'አዲስ አበባ'),
    ('Ethiopia', 'ኢትዮጵያ'),
    ('Addis Ababa, Ethiopia', 'አዲስ አበባ፣ ኢትዮጵያ')
) AS v(en, am)
ON CONFLICT (locale, source_hash) DO NOTHING;

-- How content is translated: set in the admin portal, not in code.
--   languages: one "code=Name" per line (am=Amharic). Adding a line adds a language.
CREATE TABLE IF NOT EXISTS content_translation_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    languages TEXT NOT NULL DEFAULT 'am=Amharic',
    translate_on_save BOOLEAN NOT NULL DEFAULT TRUE,
    translate_on_read BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

-- The text fields of the entities, as Entity.attribute (Property.title, Building.description).
-- The application reads them from the entities and lists each one here, switched off; a new
-- entity or field appears by itself. An admin switches a field on to have it translated.
CREATE TABLE IF NOT EXISTS content_translation_field (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(120) NOT NULL,
    enabled BOOLEAN NOT NULL,
    sample_text TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_content_translation_field UNIQUE (name)
);
