use axum::body::Body;
use axum::http::header::AUTHORIZATION;
use axum::http::{Request, StatusCode};
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::mint_token;
use lethe_server::config::Config;
use lethe_server::db::DbError;
use lethe_server::state::AppState;
use serde_json::{Value, json};
use tempfile::TempDir;
use tower::ServiceExt;

const TABLES: [&str; 10] = [
    "blob_trash",
    "blobs",
    "devices",
    "meta",
    "play_events",
    "playlist_items",
    "playlists",
    "revisions",
    "tracks",
    "uploads",
];

async fn test_state() -> (AppState, TempDir) {
    let dir = tempfile::tempdir().expect("temp dir");
    let vars = vec![(
        "LETHE_DATA_DIR".to_string(),
        dir.path().to_string_lossy().into_owned(),
    )];
    let config = Config::from_vars(vars).expect("config");
    let state = AppState::new(config).await.expect("state");
    (state, dir)
}

async fn status_json(state: &AppState, token: &str) -> (StatusCode, Value) {
    let response = app(state.clone())
        .oneshot(
            Request::get("/api/v1/status")
                .header(AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await
        .unwrap();
    let status = response.status();
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    (status, serde_json::from_slice(&bytes).expect("json body"))
}

#[tokio::test]
async fn migration_creates_every_table_and_empty_status() {
    let (state, dir) = test_state().await;
    let (_, token) = mint_token(&state.db, "test device").await.expect("token");

    for table in TABLES {
        let count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?",
        )
        .bind(table)
        .fetch_one(state.db.pool())
        .await
        .expect("sqlite_master");
        assert_eq!(count, 1, "missing table {table}");
    }

    let journal_mode: String = sqlx::query_scalar("PRAGMA journal_mode")
        .fetch_one(state.db.pool())
        .await
        .expect("journal mode");
    assert_eq!(journal_mode, "wal");

    let foreign_keys: i64 = sqlx::query_scalar("PRAGMA foreign_keys")
        .fetch_one(state.db.pool())
        .await
        .expect("foreign keys");
    assert_eq!(foreign_keys, 1);

    for child in ["lethe.db", "blobs", "uploads", "backups"] {
        assert!(
            dir.path().join(child).exists(),
            "missing data directory entry {child}"
        );
    }

    let (status, body) = status_json(&state, &token).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        body,
        json!({
            "tracks": 0,
            "playlists": 0,
            "play_events": 0,
            "devices": 1,
            "storage_used_bytes": 0,
            "quota_bytes": null,
            "revision": 0,
        })
    );
}

#[tokio::test]
async fn status_counts_live_records_and_storage() {
    let (state, _dir) = test_state().await;
    let (_, token) = mint_token(&state.db, "test device").await.expect("token");
    let pool = state.db.pool();

    sqlx::query(
        "INSERT INTO tracks (id, title, artist, album, album_artist, duration_ms, format, \
         relative_path, file_size, created_at, updated_at, revision, deleted_at) VALUES \
         ('track-1', 'T', 'A', 'Al', 'A', 1000, 'flac', 'a.flac', 10, '2026-01-01T00:00:00Z', \
          '2026-01-01T00:00:00Z', 1, NULL), \
         ('track-2', 'T2', 'A', 'Al', 'A', 1000, 'flac', 'b.flac', 10, '2026-01-01T00:00:00Z', \
          '2026-01-01T00:00:00Z', 2, '2026-01-02T00:00:00Z')",
    )
    .execute(pool)
    .await
    .expect("tracks");

    sqlx::query(
        "INSERT INTO playlists (id, name, created_at, updated_at, revision, deleted_at) VALUES \
         ('playlist-1', 'P', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', 3, NULL), \
         ('playlist-2', 'Old', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', 4, \
          '2026-01-02T00:00:00Z')",
    )
    .execute(pool)
    .await
    .expect("playlists");

    sqlx::query(
        "INSERT INTO play_events (id, track_id, device_id, played_at, offset_minutes, duration_ms, \
         listened_ms, completed, skipped, title_snapshot, artist_snapshot, album_snapshot, \
         created_at, revision) VALUES \
         ('event-1', 'track-1', 'device-1', '2026-01-01T00:00:00Z', 0, 1000, 500, 1, 0, 'T', 'A', \
          'Al', '2026-01-01T00:00:00Z', 5)",
    )
    .execute(pool)
    .await
    .expect("play events");

    sqlx::query(
        "INSERT INTO devices (id, name, token_hash, created_at, revoked_at) VALUES \
         ('device-1', 'Phone', 'hash-1', '2026-01-01T00:00:00Z', NULL), \
         ('device-2', 'Old', 'hash-2', '2026-01-01T00:00:00Z', '2026-01-02T00:00:00Z')",
    )
    .execute(pool)
    .await
    .expect("devices");

    sqlx::query(
        "INSERT INTO blobs (hash, size, media_type, created_at) VALUES \
         ('hash-a', 700, 'audio', '2026-01-01T00:00:00Z'), \
         ('hash-b', 300, 'artwork', '2026-01-01T00:00:00Z')",
    )
    .execute(pool)
    .await
    .expect("blobs");

    sqlx::query(
        "INSERT INTO revisions (mutation_id, entity_type, entity_id, op, created_at) VALUES \
         ('mutation-1', 'track', 'track-1', 'upsert', '2026-01-01T00:00:00Z')",
    )
    .execute(pool)
    .await
    .expect("revisions");

    let (status, body) = status_json(&state, &token).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        body,
        json!({
            "tracks": 1,
            "playlists": 1,
            "play_events": 1,
            "devices": 2,
            "storage_used_bytes": 1000,
            "quota_bytes": null,
            "revision": 1,
        })
    );
}

#[tokio::test]
async fn migration_is_idempotent_and_keeps_server_identity() {
    let (state, _dir) = test_state().await;
    let server_id: String = sqlx::query_scalar("SELECT value FROM meta WHERE key = 'server_id'")
        .fetch_one(state.db.pool())
        .await
        .expect("server id");
    assert!(!server_id.is_empty());

    state.db.migrate().await.expect("second migration");

    let again: String = sqlx::query_scalar("SELECT value FROM meta WHERE key = 'server_id'")
        .fetch_one(state.db.pool())
        .await
        .expect("server id");
    assert_eq!(server_id, again);
}

#[tokio::test]
async fn migration_refuses_a_newer_schema() {
    let (state, _dir) = test_state().await;

    sqlx::query("UPDATE meta SET value = '999' WHERE key = 'schema_version'")
        .execute(state.db.pool())
        .await
        .expect("bump schema");

    let error = state.db.migrate().await.expect_err("newer schema");
    assert!(
        matches!(
            error,
            DbError::NewerSchema {
                found: 999,
                supported: 1
            }
        ),
        "unexpected error: {error}"
    );
}
