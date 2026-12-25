-- A notification says who caused it and which record it is about, so the bell can lead to the
-- record and an admin is told once about one record.
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS actor_user_id UUID;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS target_type VARCHAR(100);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS target_id UUID;

-- The same alert published twice (a retry, a double submit) is written once per admin.
CREATE UNIQUE INDEX IF NOT EXISTS ux_notifications_admin_alert_once
    ON notifications (user_id, target_type, target_id)
    WHERE type = 'ADMIN_ALERT' AND target_id IS NOT NULL;

-- The bell lists an account's newest first.
CREATE INDEX IF NOT EXISTS idx_notifications_user_created ON notifications (user_id, created_at DESC);
