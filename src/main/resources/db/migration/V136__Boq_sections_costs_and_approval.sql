-- A bill of quantities the way a quantity surveyor writes it: lines grouped in sections with item
-- numbers, a kind (measured work or an amount set aside), the phase the work belongs to, wastage,
-- and what one unit costs part by part. A bill is approved by someone other than who prepared it.
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS section VARCHAR(255);
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS item_number VARCHAR(50);
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS kind VARCHAR(30) NOT NULL DEFAULT 'MEASURED';
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS phase_id UUID REFERENCES construction_phases(id) ON DELETE SET NULL;
ALTER TABLE boq_items ADD COLUMN IF NOT EXISTS wastage_percent NUMERIC(5, 2);
CREATE INDEX IF NOT EXISTS idx_boq_items_phase ON boq_items(phase_id);

ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS overhead_percent NUMERIC(5, 2);
ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS profit_percent NUMERIC(5, 2);
ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS contingency_percent NUMERIC(5, 2);
ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS prepared_by UUID;
ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS approved_by UUID;
ALTER TABLE bills_of_quantities ADD COLUMN IF NOT EXISTS approved_at TIMESTAMP;

CREATE TABLE IF NOT EXISTS boq_rate_components (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    boq_item_id UUID NOT NULL REFERENCES boq_items(id) ON DELETE CASCADE,
    kind VARCHAR(30) NOT NULL,
    description VARCHAR(255) NOT NULL,
    quantity_per_unit NUMERIC(14, 4) NOT NULL,
    unit VARCHAR(50),
    rate NUMERIC(19, 2) NOT NULL,
    listing_id UUID,
    sequence INTEGER,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_boq_rate_components_item ON boq_rate_components(boq_item_id);
