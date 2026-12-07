ALTER TABLE material_orders ADD COLUMN IF NOT EXISTS product_order_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS idx_material_orders_product_order ON material_orders (product_order_id) WHERE product_order_id IS NOT NULL;
