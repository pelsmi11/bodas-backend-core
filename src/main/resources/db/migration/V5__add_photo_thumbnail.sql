-- Display-size thumbnail generated on approval; the wall serves it instead of the original.
-- Nullable: photos approved before this migration (or whose thumbnail failed) fall back to the original.
ALTER TABLE photos ADD COLUMN IF NOT EXISTS thumbnail_s3_key VARCHAR(512);
ALTER TABLE photos ADD COLUMN IF NOT EXISTS thumbnail_width  INTEGER;
ALTER TABLE photos ADD COLUMN IF NOT EXISTS thumbnail_height INTEGER;
