-- Online payments record which provider carried them, so a payment is always verified with the
-- provider that opened its checkout. Everything so far went through Chapa.
ALTER TABLE purchase_deposits ADD COLUMN payment_provider VARCHAR(30) NOT NULL DEFAULT 'CHAPA';
ALTER TABLE purchase_balance_payments ADD COLUMN payment_provider VARCHAR(30) NOT NULL DEFAULT 'CHAPA';
ALTER TABLE product_orders ADD COLUMN payment_provider VARCHAR(30) NOT NULL DEFAULT 'CHAPA';
ALTER TABLE reservation_payment ADD COLUMN payment_provider VARCHAR(30) NOT NULL DEFAULT 'CHAPA';
