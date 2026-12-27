-- A seller's Telegram contact, stored like the other social links (full t.me URL). WhatsApp needs
-- no column: it is derived from the organization's existing phone number.
ALTER TABLE organization_contacts ADD COLUMN IF NOT EXISTS telegram_url VARCHAR(2048);
