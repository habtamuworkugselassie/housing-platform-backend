-- Sign in with Apple (iPhone app). apple_subject is Apple's stable id for the person in this app:
-- the account is found by it, because Apple may hide the person's email behind a relay address.
-- apple_refresh_token is kept only to tell Apple when the account is deleted.
ALTER TABLE users ADD COLUMN apple_subject VARCHAR(255);
ALTER TABLE users ADD COLUMN apple_refresh_token TEXT;
CREATE UNIQUE INDEX ux_users_apple_subject ON users (apple_subject);
