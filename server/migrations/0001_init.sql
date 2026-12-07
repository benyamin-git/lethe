-- Lethe sync server, schema version 1.
--
-- Timestamps are RFC 3339 UTC strings. IDs are UUID strings. Soft deletes keep
-- tombstones so devices that sync later still learn about deletions.

CREATE TABLE meta (
    key TEXT PRIMARY KEY NOT NULL,
    value TEXT NOT NULL
);

INSERT INTO meta (key, value) VALUES ('schema_version', '1');

CREATE TABLE tracks (
    id TEXT PRIMARY KEY NOT NULL,
    title TEXT NOT NULL,
    artist TEXT NOT NULL,
    album TEXT NOT NULL,
    album_artist TEXT NOT NULL,
    year INTEGER,
    track_no INTEGER,
    disc_no INTEGER,
    genre TEXT,
    composer TEXT,
    comment TEXT,
    duration_ms INTEGER NOT NULL,
    format TEXT NOT NULL,
    sample_rate INTEGER,
    channels INTEGER,
    bit_rate INTEGER,
    relative_path TEXT NOT NULL,
    file_size INTEGER NOT NULL,
    blob_hash TEXT,
    artwork_hash TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    revision INTEGER NOT NULL DEFAULT 0,
    deleted_at TEXT
);

CREATE INDEX idx_tracks_blob_hash ON tracks (blob_hash);
CREATE INDEX idx_tracks_artwork_hash ON tracks (artwork_hash);
CREATE INDEX idx_tracks_revision ON tracks (revision);
CREATE INDEX idx_tracks_deleted_at ON tracks (deleted_at);

CREATE TABLE playlists (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    description TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    revision INTEGER NOT NULL DEFAULT 0,
    deleted_at TEXT
);

CREATE INDEX idx_playlists_revision ON playlists (revision);
CREATE INDEX idx_playlists_deleted_at ON playlists (deleted_at);

CREATE TABLE playlist_items (
    id TEXT PRIMARY KEY NOT NULL,
    playlist_id TEXT NOT NULL REFERENCES playlists (id) ON DELETE CASCADE,
    track_id TEXT NOT NULL REFERENCES tracks (id),
    position REAL NOT NULL,
    added_at TEXT NOT NULL
);

CREATE INDEX idx_playlist_items_playlist_position
    ON playlist_items (playlist_id, position);
CREATE INDEX idx_playlist_items_track ON playlist_items (track_id);

CREATE TABLE play_events (
    id TEXT PRIMARY KEY NOT NULL,
    track_id TEXT NOT NULL REFERENCES tracks (id),
    device_id TEXT NOT NULL,
    played_at TEXT NOT NULL,
    offset_minutes INTEGER NOT NULL,
    duration_ms INTEGER NOT NULL,
    listened_ms INTEGER NOT NULL,
    completed INTEGER NOT NULL,
    skipped INTEGER NOT NULL,
    title_snapshot TEXT NOT NULL,
    artist_snapshot TEXT NOT NULL,
    album_snapshot TEXT NOT NULL,
    genre_snapshot TEXT,
    artwork_hash_snapshot TEXT,
    created_at TEXT NOT NULL,
    revision INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX idx_play_events_track ON play_events (track_id);
CREATE INDEX idx_play_events_device ON play_events (device_id);
CREATE INDEX idx_play_events_played_at ON play_events (played_at);
CREATE INDEX idx_play_events_revision ON play_events (revision);

CREATE TABLE devices (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    token_hash TEXT NOT NULL UNIQUE,
    created_at TEXT NOT NULL,
    last_seen_at TEXT,
    last_pull_revision INTEGER,
    revoked_at TEXT
);

CREATE TABLE revisions (
    revision INTEGER PRIMARY KEY AUTOINCREMENT,
    mutation_id TEXT UNIQUE,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    op TEXT NOT NULL,
    created_at TEXT NOT NULL
);

CREATE INDEX idx_revisions_entity ON revisions (entity_type, entity_id);

CREATE TABLE blobs (
    hash TEXT PRIMARY KEY NOT NULL,
    size INTEGER NOT NULL,
    media_type TEXT NOT NULL,
    created_at TEXT NOT NULL,
    deleted_at TEXT
);

CREATE INDEX idx_blobs_deleted_at ON blobs (deleted_at);

CREATE TABLE uploads (
    id TEXT PRIMARY KEY NOT NULL,
    hash TEXT NOT NULL,
    offset INTEGER NOT NULL DEFAULT 0,
    temp_path TEXT NOT NULL,
    created_at TEXT NOT NULL,
    expires_at TEXT NOT NULL
);

CREATE INDEX idx_uploads_hash ON uploads (hash);
CREATE INDEX idx_uploads_expires_at ON uploads (expires_at);

CREATE TABLE blob_trash (
    hash TEXT PRIMARY KEY NOT NULL,
    reason TEXT NOT NULL,
    deleted_at TEXT NOT NULL,
    purge_after TEXT NOT NULL
);

CREATE INDEX idx_blob_trash_purge_after ON blob_trash (purge_after);
