-- Who a buyer's bank transfer was sent to: the seller (the default) or the platform's account.
-- Until now the buyer was only ever shown the platform's account, so transfers already reported
-- are marked as sent to the platform.

ALTER TABLE purchase_balance_payments ADD COLUMN paid_to VARCHAR(16);
UPDATE purchase_balance_payments SET paid_to = 'PLATFORM' WHERE channel = 'BANK_TRANSFER';

ALTER TABLE product_orders ADD COLUMN paid_to VARCHAR(16);
UPDATE product_orders
SET paid_to = 'PLATFORM'
WHERE payment_method = 'BANK_TRANSFER'
  AND payment_status IN ('SUBMITTED', 'PAID');
