ALTER TABLE tracks ADD COLUMN youtube_id TEXT;
CREATE INDEX idx_tracks_youtube_id ON tracks (youtube_id);
UPDATE meta SET value = '3' WHERE key = 'schema_version';
