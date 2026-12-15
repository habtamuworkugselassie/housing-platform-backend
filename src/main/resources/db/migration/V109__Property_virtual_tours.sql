-- 360-degree virtual tours. A property's tour is an external link from a known 360-degree host
-- (shown in an iframe), uploaded panoramas (one per room), or both. The panorama files live in the
-- uploads folder like property photos; only their URL is stored here.
ALTER TABLE properties ADD COLUMN IF NOT EXISTS virtual_tour_url VARCHAR(500);

CREATE TABLE IF NOT EXISTS property_tour_scenes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    property_id UUID NOT NULL REFERENCES properties (id) ON DELETE CASCADE,
    title VARCHAR(80) NOT NULL,
    image_url VARCHAR(500) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    initial_yaw DOUBLE PRECISION,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_property_tour_scenes_property
    ON property_tour_scenes (property_id, sort_order);
