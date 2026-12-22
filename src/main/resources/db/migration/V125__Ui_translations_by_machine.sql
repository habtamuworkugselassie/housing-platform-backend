-- A sentence of the site's own text can now be translated by the machine when no one has typed
-- its translation. Who wrote a row is kept, so an admin can find the machine's ones and correct them.
ALTER TABLE ui_translation ADD COLUMN IF NOT EXISTS origin VARCHAR(16) NOT NULL DEFAULT 'ADMIN';
