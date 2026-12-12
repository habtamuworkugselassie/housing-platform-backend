-- Cancelling and returning a sale, for every kind of sale (properties, products, services).
--
-- Who cancelled decides what goes back: a seller who cancels refunds everything; a buyer who
-- cancels after the seller accepted gets the percentage a super admin configured, once the
-- cooling-off period is over. Each order keeps the terms it was placed under, so changing the
-- setting never alters a deal already made. After a sale is done there is no cancelling:
-- products can be returned under the seller's return policy, and either side can open a dispute
-- that an admin resolves.

-- ---------------------------------------------------------------- property purchase orders
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS cancelled_by           VARCHAR(16);
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS accepted_at            TIMESTAMP;
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS cancel_refund_percent  NUMERIC(5, 2);
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS cooling_off_days       INTEGER;
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS refund_account         VARCHAR(500);
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_status         VARCHAR(16);
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_reason         TEXT;
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_opened_by      VARCHAR(16);
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_opened_at      TIMESTAMP;
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_resolution     TEXT;
ALTER TABLE property_purchase_orders ADD COLUMN IF NOT EXISTS dispute_resolved_at    TIMESTAMP;

-- When the seller accepted, from the order's own history. Orders placed before today carry no
-- recorded terms (cancel_refund_percent stays NULL): they keep the rule in the deposit terms
-- their buyers signed, which lets the provider keep up to 10% of the deposit.
UPDATE property_purchase_orders o
SET accepted_at = (SELECT MIN(h.changed_at)
                   FROM purchase_order_status_history h
                   WHERE h.purchase_order_id = o.id
                     AND h.from_status = 'PENDING_SELLER_REVIEW'
                     AND h.to_status IN ('AWAITING_FINANCING', 'AWAITING_PAYMENT'))
WHERE o.accepted_at IS NULL;

-- What a closed order's deposit sends back and what it keeps. FORFEITED: paid, nothing owed back.
ALTER TABLE purchase_deposits ADD COLUMN IF NOT EXISTS refund_amount   NUMERIC(19, 2);
ALTER TABLE purchase_deposits ADD COLUMN IF NOT EXISTS retained_amount NUMERIC(19, 2);
ALTER TABLE purchase_deposits DROP CONSTRAINT IF EXISTS chk_purchase_deposits_status;
ALTER TABLE purchase_deposits ADD CONSTRAINT chk_purchase_deposits_status
    CHECK (status IN ('DUE', 'PENDING', 'PAID', 'FAILED', 'CANCELLED', 'WAIVED', 'REFUND_PENDING', 'REFUNDED', 'FORFEITED'));
UPDATE purchase_deposits SET refund_amount = amount, retained_amount = 0
 WHERE status IN ('REFUND_PENDING', 'REFUNDED') AND refund_amount IS NULL;

-- ---------------------------------------------------------------- marketplace orders
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS cancelled_by           VARCHAR(16);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS cancel_refund_percent  NUMERIC(5, 2);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS cooling_off_days       INTEGER;
-- Money owed back after a cancellation, a return or a dispute: NONE, PENDING, REFUNDED.
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS refund_status          VARCHAR(16) NOT NULL DEFAULT 'NONE';
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS refund_amount          NUMERIC(19, 2);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS retained_amount        NUMERIC(19, 2);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS refund_reference       VARCHAR(255);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS refunded_at            TIMESTAMP;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS refund_account         VARCHAR(500);
-- A return of delivered goods: REQUESTED, APPROVED, DECLINED, RECEIVED.
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_status          VARCHAR(16);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_reason          TEXT;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_requested_at    TIMESTAMP;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_decision_note   TEXT;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_decided_at      TIMESTAMP;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS return_received_at     TIMESTAMP;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_status         VARCHAR(16);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_reason         TEXT;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_opened_by      VARCHAR(16);
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_opened_at      TIMESTAMP;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_resolution     TEXT;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS dispute_resolved_at    TIMESTAMP;
CREATE INDEX IF NOT EXISTS idx_product_orders_refund_status ON product_orders (refund_status);

-- ---------------------------------------------------------------- deposit terms
-- A new version of the deposit terms states the buyer's own cancellation terms instead of a
-- fixed "up to ten percent". Copied from the active row so admin edits carry over; if an admin
-- reworded clause 3.3 the replace finds nothing and the text is published unchanged.
INSERT INTO agreement_templates
    (id, type, template_version, title, body, issue_trigger, applies_to, sequence, blocks_completion, active, created_at, updated_at, created_by)
SELECT
    'a1000000-0000-4000-8000-000000000007',
    t.type,
    t.template_version + 1,
    t.title,
    replace(
        t.body,
        E'3.3 If the Buyer withdraws after paying the deposit for reasons other than those in clause 3.2, the Provider may retain a handling fee of up to ten percent (10%) of the deposit to cover costs incurred, and refunds the balance.',
        E'3.3 If the Buyer withdraws before the Seller accepts the order, or within {{cancel.coolingOffDays}} day(s) after the Seller accepts it, the deposit is refunded in full. If the Buyer withdraws later for reasons other than those in clause 3.2, the Provider refunds {{cancel.refundPercent}}% of the deposit and retains the remaining {{cancel.retainedPercent}}% to cover costs incurred.'),
    t.issue_trigger, t.applies_to, t.sequence, t.blocks_completion, TRUE, NOW(), NOW(), 'system'
FROM agreement_templates t
WHERE t.type = 'RESERVATION_DEPOSIT_TERMS' AND t.active = TRUE
  AND NOT EXISTS (SELECT 1 FROM agreement_templates x WHERE x.id = 'a1000000-0000-4000-8000-000000000007')
ORDER BY t.template_version DESC
LIMIT 1;

UPDATE agreement_templates SET active = FALSE, updated_at = NOW()
 WHERE type = 'RESERVATION_DEPOSIT_TERMS' AND active = TRUE
   AND id <> 'a1000000-0000-4000-8000-000000000007'
   AND EXISTS (SELECT 1 FROM agreement_templates x WHERE x.id = 'a1000000-0000-4000-8000-000000000007');
