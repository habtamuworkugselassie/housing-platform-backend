-- The double-entry ledger: accounts, transactions and their debit and credit items.
-- An independent module (com.housingplatform.ledger): no foreign key leaves these tables.

CREATE TABLE ledger_accounts (
    id           UUID PRIMARY KEY,
    account_code VARCHAR(40)    NOT NULL,
    owner_type   VARCHAR(20)    NOT NULL,
    owner_key    VARCHAR(64)    NOT NULL,
    owner_name   VARCHAR(255),
    currency     VARCHAR(3)     NOT NULL,
    balance      NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at   TIMESTAMP      NOT NULL,
    version      BIGINT,
    CONSTRAINT uq_ledger_account UNIQUE (account_code, owner_key, currency)
);

-- The sale or deal a group of transactions belongs to: one property order, one marketplace order,
-- one sponsorship reservation, one tender, one loan.
CREATE TABLE ledger_operations (
    id          UUID PRIMARY KEY,
    kind        VARCHAR(30)  NOT NULL,
    subject_key VARCHAR(80)  NOT NULL,
    subject_id  UUID,
    reference   VARCHAR(80),
    title       VARCHAR(255),
    buyer_id    UUID,
    buyer_name  VARCHAR(255),
    seller_id   UUID,
    seller_name VARCHAR(255),
    opened_at   TIMESTAMP    NOT NULL,
    CONSTRAINT uq_ledger_operation UNIQUE (kind, subject_key)
);

CREATE INDEX idx_ledger_operations_reference ON ledger_operations (reference);

-- What an operation's money concerns: the property, each listing of an order, the tender.
-- One generic table, so a new kind of record needs no new column.
CREATE TABLE ledger_links (
    id           UUID PRIMARY KEY,
    operation_id UUID        NOT NULL REFERENCES ledger_operations (id),
    link_type    VARCHAR(30) NOT NULL,
    ref_id       UUID        NOT NULL,
    label        VARCHAR(255),
    amount       NUMERIC(19, 2),
    CONSTRAINT uq_ledger_link UNIQUE (operation_id, link_type, ref_id)
);

CREATE INDEX idx_ledger_links_ref ON ledger_links (link_type, ref_id);

CREATE TABLE ledger_transactions (
    id                     UUID PRIMARY KEY,
    reference_number       VARCHAR(40)    NOT NULL,
    operation_id           UUID           NOT NULL REFERENCES ledger_operations (id),
    type                   VARCHAR(40)    NOT NULL,
    -- What the money is for: PROPERTY_RESERVATION, PROPERTY_PURCHASE, MARKET_ORDER, SPONSORSHIP...
    purpose                VARCHAR(40)    NOT NULL,
    transaction_date       TIMESTAMP      NOT NULL,
    description            VARCHAR(500)   NOT NULL,
    amount                 NUMERIC(19, 2) NOT NULL,
    currency               VARCHAR(3)     NOT NULL,
    goods_vat_amount       NUMERIC(19, 2),
    -- When paid in another currency than the price was set in: the original amount and the rate.
    base_amount            NUMERIC(19, 2),
    base_currency          VARCHAR(3),
    exchange_rate          NUMERIC(19, 6),
    idempotency_key        VARCHAR(160)   NOT NULL,
    source_type            VARCHAR(40)    NOT NULL,
    source_id              UUID,
    order_reference        VARCHAR(80),
    channel                VARCHAR(20),
    provider               VARCHAR(30),
    external_reference     VARCHAR(255),
    payer_id               UUID,
    payer_name             VARCHAR(255),
    payee_id               UUID,
    payee_name             VARCHAR(255),
    related_transaction_id UUID REFERENCES ledger_transactions (id),
    relationship           VARCHAR(20),
    actor_user_id          UUID,
    created_at             TIMESTAMP      NOT NULL,
    CONSTRAINT uq_ledger_transaction_reference UNIQUE (reference_number),
    CONSTRAINT uq_ledger_transaction_idempotency UNIQUE (idempotency_key),
    CONSTRAINT chk_ledger_transaction_amount CHECK (amount > 0)
);

CREATE INDEX idx_ledger_transactions_created ON ledger_transactions (created_at DESC);
CREATE INDEX idx_ledger_transactions_operation ON ledger_transactions (operation_id);
CREATE INDEX idx_ledger_transactions_purpose ON ledger_transactions (purpose);
CREATE INDEX idx_ledger_transactions_date ON ledger_transactions (transaction_date);
CREATE INDEX idx_ledger_transactions_source ON ledger_transactions (source_type, source_id);
CREATE INDEX idx_ledger_transactions_order ON ledger_transactions (order_reference);
CREATE INDEX idx_ledger_transactions_payer ON ledger_transactions (payer_id);
CREATE INDEX idx_ledger_transactions_payee ON ledger_transactions (payee_id);
CREATE INDEX idx_ledger_transactions_related ON ledger_transactions (related_transaction_id);

CREATE TABLE ledger_transaction_items (
    id             UUID PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES ledger_transactions (id),
    line_number    INTEGER        NOT NULL,
    account_id     UUID           NOT NULL REFERENCES ledger_accounts (id),
    account_code   VARCHAR(40)    NOT NULL,
    -- The line's own purpose: the transaction's, or SERVICE_FEE, VAT, CANCELLATION_RETAINED.
    purpose        VARCHAR(40)    NOT NULL,
    debit_amount   NUMERIC(19, 2) NOT NULL DEFAULT 0,
    credit_amount  NUMERIC(19, 2) NOT NULL DEFAULT 0,
    balance_after  NUMERIC(19, 2) NOT NULL,
    description    VARCHAR(255),
    CONSTRAINT uq_ledger_item_line UNIQUE (transaction_id, line_number),
    -- A line is a debit or a credit, never both and never negative.
    CONSTRAINT chk_ledger_item_amounts CHECK (
        debit_amount >= 0 AND credit_amount >= 0
        AND (debit_amount = 0 OR credit_amount = 0)
        AND (debit_amount > 0 OR credit_amount > 0))
);

CREATE INDEX idx_ledger_items_account ON ledger_transaction_items (account_id);
CREATE INDEX idx_ledger_items_code ON ledger_transaction_items (account_code);
CREATE INDEX idx_ledger_items_purpose ON ledger_transaction_items (purpose);

-- The books are written once. A mistake is corrected by a reversing transaction, so the database
-- refuses to change or remove what was posted, whoever asks.
CREATE FUNCTION ledger_forbid_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The ledger is append-only: % on % is not allowed; post a reversal instead',
        TG_OP, TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER ledger_transactions_append_only
    BEFORE UPDATE OR DELETE ON ledger_transactions
    FOR EACH ROW EXECUTE FUNCTION ledger_forbid_change();

CREATE TRIGGER ledger_transaction_items_append_only
    BEFORE UPDATE OR DELETE ON ledger_transaction_items
    FOR EACH ROW EXECUTE FUNCTION ledger_forbid_change();

CREATE TRIGGER ledger_links_append_only
    BEFORE UPDATE OR DELETE ON ledger_links
    FOR EACH ROW EXECUTE FUNCTION ledger_forbid_change();

-- Debits equal credits in every transaction, checked when the posting commits.
CREATE FUNCTION ledger_require_balanced() RETURNS trigger AS $$
DECLARE
    v_debit  NUMERIC(19, 2);
    v_credit NUMERIC(19, 2);
BEGIN
    SELECT COALESCE(SUM(debit_amount), 0), COALESCE(SUM(credit_amount), 0)
      INTO v_debit, v_credit
      FROM ledger_transaction_items
     WHERE transaction_id = NEW.transaction_id;
    IF v_debit <> v_credit THEN
        RAISE EXCEPTION 'Unbalanced ledger transaction %: debits %, credits %',
            NEW.transaction_id, v_debit, v_credit;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ledger_transaction_items_balanced
    AFTER INSERT ON ledger_transaction_items
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger_require_balanced();

-- Entries finance writes by hand: a provider's payout, a payout to a seller, tax paid over, an
-- offline payment, a correction, a reversal. One person prepares, a different person approves;
-- only then is the transaction posted.
CREATE TABLE ledger_journal_requests (
    id                     UUID PRIMARY KEY,
    kind                   VARCHAR(40)    NOT NULL,
    status                 VARCHAR(20)    NOT NULL,
    amount                 NUMERIC(19, 2),
    currency               VARCHAR(3),
    fee_amount             NUMERIC(19, 2),
    provider               VARCHAR(30),
    party_type             VARCHAR(20),
    party_id               UUID,
    party_name             VARCHAR(255),
    external_reference     VARCHAR(255),
    occurred_on            DATE,
    note                   VARCHAR(1000),
    lines_json             TEXT,
    target_transaction_id  UUID,
    operation_kind         VARCHAR(30),
    operation_subject_id   UUID,
    operation_reference    VARCHAR(80),
    operation_title        VARCHAR(255),
    request_key            VARCHAR(160),
    prepared_by            UUID,
    prepared_by_name       VARCHAR(255),
    prepared_at            TIMESTAMP      NOT NULL,
    decided_by             UUID,
    decided_by_name        VARCHAR(255),
    decided_at             TIMESTAMP,
    decision_note          VARCHAR(1000),
    posted_transaction_id  UUID REFERENCES ledger_transactions (id),
    version                BIGINT,
    CONSTRAINT uq_ledger_journal_request_key UNIQUE (request_key)
);

CREATE INDEX idx_ledger_journal_requests_status ON ledger_journal_requests (status, prepared_at);
CREATE INDEX idx_ledger_journal_requests_subject ON ledger_journal_requests (operation_kind, operation_subject_id);

-- Where a seller is paid out: the bank account they gave. One per owner.
CREATE TABLE ledger_payout_accounts (
    id             UUID PRIMARY KEY,
    owner_type     VARCHAR(20)  NOT NULL,
    owner_key      VARCHAR(64)  NOT NULL,
    owner_name     VARCHAR(255),
    bank_name      VARCHAR(120) NOT NULL,
    account_name   VARCHAR(160),
    account_number VARCHAR(64)  NOT NULL,
    branch         VARCHAR(120),
    updated_by     UUID,
    updated_at     TIMESTAMP    NOT NULL,
    CONSTRAINT uq_ledger_payout_account UNIQUE (owner_type, owner_key)
);
