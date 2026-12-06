-- Products & services marketplace: category tree with attribute schemas, listings for every
-- organization type, per-listing attributes for filtering and comparison, price history.
-- Supplier subcategories become the Materials group; existing supplier materials become listings.

CREATE TABLE IF NOT EXISTS market_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id UUID REFERENCES market_categories(id) ON DELETE SET NULL,
    slug VARCHAR(100) NOT NULL,
    name_en VARCHAR(255) NOT NULL,
    name_am VARCHAR(255),
    kind VARCHAR(20) NOT NULL DEFAULT 'PRODUCT',
    allowed_org_types VARCHAR(500) NOT NULL DEFAULT 'SUPPLIER',
    base_unit VARCHAR(40),
    attribute_schema TEXT,
    tenderable BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    legacy_subcategory_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_market_categories_slug UNIQUE (slug)
);
CREATE INDEX IF NOT EXISTS idx_market_categories_parent ON market_categories(parent_id);

CREATE TABLE IF NOT EXISTS market_listings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    category_id UUID NOT NULL REFERENCES market_categories(id),
    kind VARCHAR(20) NOT NULL,
    title VARCHAR(255) NOT NULL,
    slug VARCHAR(160) NOT NULL,
    description_en TEXT,
    description_am TEXT,
    price_model VARCHAR(20) NOT NULL DEFAULT 'PER_UNIT',
    unit_price NUMERIC(19, 2),
    price_from NUMERIC(19, 2),
    price_to NUMERIC(19, 2),
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    unit VARCHAR(40),
    vat_inclusive BOOLEAN NOT NULL DEFAULT TRUE,
    min_order_qty NUMERIC(19, 2),
    stock_qty NUMERIC(19, 2),
    lead_time_days INTEGER,
    delivery_areas VARCHAR(500),
    service_area VARCHAR(255),
    brand VARCHAR(255),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    featured BOOLEAN NOT NULL DEFAULT FALSE,
    view_count BIGINT NOT NULL DEFAULT 0,
    enquiry_count BIGINT NOT NULL DEFAULT 0,
    rating_avg NUMERIC(3, 2),
    rating_count INTEGER NOT NULL DEFAULT 0,
    material_id UUID,
    published_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_market_listings_slug UNIQUE (slug)
);
CREATE INDEX IF NOT EXISTS idx_market_listings_org ON market_listings(organization_id);
CREATE INDEX IF NOT EXISTS idx_market_listings_category ON market_listings(category_id);
CREATE INDEX IF NOT EXISTS idx_market_listings_status_kind ON market_listings(status, kind);
CREATE INDEX IF NOT EXISTS idx_market_listings_price ON market_listings(unit_price);

CREATE TABLE IF NOT EXISTS market_listing_attributes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id UUID NOT NULL REFERENCES market_listings(id) ON DELETE CASCADE,
    attr_key VARCHAR(80) NOT NULL,
    value_text VARCHAR(500),
    value_number NUMERIC(19, 4),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_market_listing_attr UNIQUE (listing_id, attr_key)
);
CREATE INDEX IF NOT EXISTS idx_market_listing_attr_key ON market_listing_attributes(attr_key, value_text);
CREATE INDEX IF NOT EXISTS idx_market_listing_attr_num ON market_listing_attributes(attr_key, value_number);

CREATE TABLE IF NOT EXISTS market_listing_price_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id UUID NOT NULL REFERENCES market_listings(id) ON DELETE CASCADE,
    unit_price NUMERIC(19, 2),
    price_from NUMERIC(19, 2),
    price_to NUMERIC(19, 2),
    currency VARCHAR(10) NOT NULL DEFAULT 'ETB',
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_market_price_history_listing ON market_listing_price_history(listing_id, recorded_at);

ALTER TABLE media_attachments ADD COLUMN IF NOT EXISTS listing_id UUID REFERENCES market_listings(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS idx_media_attachments_listing ON media_attachments(listing_id);

ALTER TABLE listing_enquiry ADD COLUMN IF NOT EXISTS listing_id UUID REFERENCES market_listings(id) ON DELETE SET NULL;

-- Materials group inherits the supplier subcategories (slugs kept, prefixed to avoid clashes).
INSERT INTO market_categories (slug, name_en, kind, allowed_org_types, sort_order, active)
VALUES ('materials', 'Construction materials', 'PRODUCT', 'SUPPLIER', 10, TRUE)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO market_categories (parent_id, slug, name_en, kind, allowed_org_types, sort_order, active, legacy_subcategory_id)
SELECT c.id, LOWER('materials-' || s.slug), s.name, 'PRODUCT', 'SUPPLIER', 100 + s.sort_order, s.active, s.id
FROM supplier_subcategories s
CROSS JOIN (SELECT id FROM market_categories WHERE slug = 'materials') c
WHERE NOT EXISTS (SELECT 1 FROM market_categories m WHERE m.legacy_subcategory_id = s.id);

INSERT INTO market_categories (parent_id, slug, name_en, kind, allowed_org_types, sort_order, active)
SELECT c.id, 'materials-other', 'Other materials', 'PRODUCT', 'SUPPLIER', 999, TRUE
FROM (SELECT id FROM market_categories WHERE slug = 'materials') c
WHERE NOT EXISTS (SELECT 1 FROM market_categories WHERE slug = 'materials-other');

-- Every supplier material becomes a draft-or-published product listing owned by its supplier.
INSERT INTO market_listings (organization_id, category_id, kind, title, slug, description_en, price_model,
                             unit_price, currency, unit, stock_qty, brand, status, material_id, published_at, created_at)
SELECT m.supplier_id,
       COALESCE(
         (SELECT mc.id FROM market_categories mc
            JOIN supplier_subcategories s ON s.id = mc.legacy_subcategory_id
           WHERE UPPER(s.slug) = UPPER(m.category) LIMIT 1),
         (SELECT id FROM market_categories WHERE slug = 'materials-other')),
       'PRODUCT',
       m.name,
       'm-' || REPLACE(m.id::text, '-', ''),
       m.description,
       'PER_UNIT',
       m.unit_price,
       'ETB',
       m.unit,
       m.available_quantity,
       m.brand,
       CASE WHEN m.status = 'AVAILABLE' THEN 'PUBLISHED' ELSE 'PAUSED' END,
       m.id,
       CASE WHEN m.status = 'AVAILABLE' THEN m.created_at END,
       m.created_at
FROM materials m
WHERE EXISTS (SELECT 1 FROM organizations o WHERE o.id = m.supplier_id)
  AND NOT EXISTS (SELECT 1 FROM market_listings l WHERE l.material_id = m.id);
