ALTER TABLE tracks ADD COLUMN favourite INTEGER NOT NULL DEFAULT 0;

UPDATE meta SET value = '2' WHERE key = 'schema_version';
