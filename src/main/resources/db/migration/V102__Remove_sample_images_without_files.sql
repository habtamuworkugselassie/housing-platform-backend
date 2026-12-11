-- The sample companies and properties from V22 point at /realestates/... images. Those files were
-- removed from the repository long ago, so every one of these URLs answers 404: the home page and
-- property lists logged failed requests and showed broken pictures. Dropping the dead rows lets the
-- pages show their normal "no photo" placeholder; the companies and properties themselves stay.
DELETE FROM media_attachments WHERE image_url LIKE '/realestates/%';
