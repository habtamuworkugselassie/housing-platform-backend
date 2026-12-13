-- Translations of the site's own text, typed in the admin portal (Settings > Translations) so a
-- wording can be added or corrected without a release. The key is the English sentence itself; its
-- hash carries the uniqueness, since a sentence can be longer than an index allows.
CREATE TABLE IF NOT EXISTS ui_translation (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    locale VARCHAR(8) NOT NULL,
    source_hash VARCHAR(64) NOT NULL,
    source_text TEXT NOT NULL,
    translated_text TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_ui_translation UNIQUE (locale, source_hash)
);
