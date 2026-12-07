-- Product orders can be placed for a construction project from a bill of quantities: the
-- order remembers the project and bill, and each item the bill line it fulfils. Loose references
-- (no foreign key): an order outlives a deleted bill.
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS project_id UUID;
ALTER TABLE product_orders ADD COLUMN IF NOT EXISTS boq_id UUID;
ALTER TABLE product_order_items ADD COLUMN IF NOT EXISTS boq_item_id UUID;
CREATE INDEX IF NOT EXISTS idx_product_orders_project ON product_orders(project_id);
CREATE INDEX IF NOT EXISTS idx_product_order_items_boq_item ON product_order_items(boq_item_id);
