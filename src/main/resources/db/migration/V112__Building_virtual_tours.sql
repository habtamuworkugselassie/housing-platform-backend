-- 360-degree tours for buildings, as for properties (V109): an external tour link, uploaded
-- panoramas, or both. A scene belongs to a property or to a building, never both.
ALTER TABLE buildings ADD COLUMN IF NOT EXISTS virtual_tour_url VARCHAR(500);

ALTER TABLE property_tour_scenes ALTER COLUMN property_id DROP NOT NULL;
ALTER TABLE property_tour_scenes ADD COLUMN IF NOT EXISTS building_id UUID REFERENCES buildings (id) ON DELETE CASCADE;
ALTER TABLE property_tour_scenes DROP CONSTRAINT IF EXISTS chk_tour_scene_owner;
ALTER TABLE property_tour_scenes ADD CONSTRAINT chk_tour_scene_owner CHECK (
    (CASE WHEN property_id IS NOT NULL THEN 1 ELSE 0 END
   + CASE WHEN building_id IS NOT NULL THEN 1 ELSE 0 END) = 1
);
CREATE INDEX IF NOT EXISTS idx_property_tour_scenes_building
    ON property_tour_scenes (building_id, sort_order);
