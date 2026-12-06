-- Marketplace phase 2: quote requests (RFQ) with seller quotes, and product purchase orders
-- with online (Chapa) or bank-transfer payment, delivery tracking and a status history.

CREATE TABLE IF NOT EXISTS quote_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id UUID NOT NULL REFERENCES market_listings(id) ON DELETE CASCADE,
    seller_org_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    buyer_user_id UUID NOT NULL,
    buyer_org_id UUID,
    quantity NUMERIC(19, 2),
    unit VARCHAR(40),
    message TEXT,
    delivery_region VARCHAR(255),
    needed_by DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    decline_reason VARCHAR(500),
    expires_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_quote_requests_buyer ON quote_requests(buyer_user_id);
CREATE INDEX IF NOT EXISTS idx_quote_requests_seller ON quote_requests(seller_org_id, status);

CREATE TABLE IF NOT EXISTS quotes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    quote_request_id UUID NOT NULL REFERENCES quote_requests(id) ON DELETE CASCADE,
    unit_price NUMERIC(19, 2) NOT NULL,
    quantity NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    vat_inclusive BOOLEAN NOT NULL DEFAULT TRUE,
    lead_time_days INTEGER,
    valid_until DATE,
    notes TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'SENT',
    order_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_quotes_request ON quotes(quote_request_id);

CREATE TABLE IF NOT EXISTS product_orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_number VARCHAR(40) NOT NULL,
    seller_org_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    buyer_user_id UUID NOT NULL,
    buyer_org_id UUID,
    quote_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'PLACED',
    payment_method VARCHAR(20) NOT NULL DEFAULT 'ONLINE',
    payment_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    subtotal NUMERIC(19, 2) NOT NULL DEFAULT 0,
    vat_amount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    fee_markup_percent NUMERIC(7, 3),
    fee_markup_amount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    fee_vat_rate NUMERIC(7, 3),
    fee_vat_amount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    total NUMERIC(19, 2) NOT NULL DEFAULT 0,
    delivery_address VARCHAR(500),
    delivery_region VARCHAR(255),
    contact_phone VARCHAR(40),
    contact_email VARCHAR(255),
    notes TEXT,
    seller_note TEXT,
    reject_reason VARCHAR(500),
    cancel_reason VARCHAR(500),
    tx_ref VARCHAR(40),
    checkout_url VARCHAR(1000),
    payment_attempts INTEGER NOT NULL DEFAULT 0,
    payment_reference VARCHAR(255),
    paid_at TIMESTAMP,
    slip_url VARCHAR(500),
    slip_file_name VARCHAR(255),
    slip_content_type VARCHAR(100),
    accepted_at TIMESTAMP,
    dispatched_at TIMESTAMP,
    delivered_at TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_product_orders_number UNIQUE (order_number)
);
CREATE INDEX IF NOT EXISTS idx_product_orders_buyer ON product_orders(buyer_user_id);
CREATE INDEX IF NOT EXISTS idx_product_orders_seller ON product_orders(seller_org_id, status);
CREATE INDEX IF NOT EXISTS idx_product_orders_tx_ref ON product_orders(tx_ref);

CREATE TABLE IF NOT EXISTS product_order_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES product_orders(id) ON DELETE CASCADE,
    listing_id UUID REFERENCES market_listings(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    unit VARCHAR(40),
    quantity NUMERIC(19, 2) NOT NULL,
    unit_price NUMERIC(19, 2) NOT NULL,
    vat_inclusive BOOLEAN NOT NULL DEFAULT TRUE,
    line_total NUMERIC(19, 2) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_product_order_items_order ON product_order_items(order_id);

CREATE TABLE IF NOT EXISTS product_order_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES product_orders(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    note VARCHAR(1000),
    actor_user_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_product_order_history_order ON product_order_history(order_id);
