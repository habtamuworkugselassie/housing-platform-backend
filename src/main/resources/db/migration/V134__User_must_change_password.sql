-- An account that signed in with the shared starting password of a seeded company account is
-- held to the password change until it chooses its own (PasswordChangeRequiredFilter).
ALTER TABLE users ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
