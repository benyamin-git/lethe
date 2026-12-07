use axum::body::Body;
use axum::http::header::{AUTHORIZATION, CONTENT_TYPE};
use axum::http::{Method, Request, StatusCode};
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::mint_token;
use lethe_server::config::Config;
use lethe_server::state::AppState;
use serde_json::{Value, json};
use tempfile::TempDir;
use tower::ServiceExt;
use uuid::Uuid;

async fn fixture() -> (AppState, TempDir, String) {
    let dir = tempfile::tempdir().expect("temp dir");
    let vars = vec![(
        "LETHE_DATA_DIR".to_string(),
        dir.path().to_string_lossy().into_owned(),
    )];
    let config = Config::from_vars(vars).expect("config");
    let state = AppState::new(config).await.expect("state");
    let (_, token) = mint_token(&state.db, "Device A").await.expect("token");
    (state, dir, token)
}

async fn call(
    state: &AppState,
    method: Method,
    uri: &str,
    token: &str,
    body: Option<Value>,
) -> (StatusCode, Value) {
    let mut request = Request::builder()
        .method(method)
        .uri(uri)
        .header(AUTHORIZATION, format!("Bearer {token}"));

    let body = match body {
        Some(value) => {
            request = request.header(CONTENT_TYPE, "application/json");
            Body::from(serde_json::to_vec(&value).expect("json body"))
        }
        None => Body::empty(),
    };

    let response = app(state.clone())
        .oneshot(request.body(body).expect("request"))
        .await
        .expect("response");
    let status = response.status();
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    let value = serde_json::from_slice(&bytes).unwrap_or(Value::Null);
    (status, value)
}

async fn push(state: &AppState, token: &str, mutations: Value) -> Value {
    let (status, body) = call(
        state,
        Method::POST,
        "/api/v1/sync/push",
        token,
        Some(json!({ "mutations": mutations })),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    body
}

async fn pull(state: &AppState, token: &str, cursor: i64) -> Value {
    let (status, body) = call(
        state,
        Method::GET,
        &format!("/api/v1/sync?cursor={cursor}&limit=500"),
        token,
        None,
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    body
}

fn track_payload(title: &str, blob_hash: &str) -> Value {
    json!({
        "title": title,
        "artist": "Artist",
        "album": "Album",
        "album_artist": "Album Artist",
        "year": 2024,
        "track_no": 1,
        "disc_no": 1,
        "genre": "Rock",
        "composer": null,
        "comment": null,
        "duration_ms": 180_000,
        "format": "flac",
        "sample_rate": 44_100,
        "channels": 2,
        "bit_rate": 900_000,
        "relative_path": format!("Artist/Album/{title}.flac"),
        "file_size": 4,
        "blob_hash": blob_hash,
        "artwork_hash": null,
    })
}

fn track_mutation(mutation_id: &str, id: Uuid, base: i64, title: &str, blob: &str) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": "track",
        "entity_id": id.to_string(),
        "op": "upsert",
        "base_revision": base,
        "payload": track_payload(title, blob),
    })
}

fn op_mutation(id: Uuid, op: &str, base: i64, mutation_id: &str) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": "track",
        "entity_id": id.to_string(),
        "op": op,
        "base_revision": base,
        "payload": null,
    })
}

async fn insert_blob(state: &AppState, hash: &str, content: &[u8]) {
    let path = state.blobs.path_for(hash);
    std::fs::create_dir_all(path.parent().expect("parent")).expect("blob dir");
    std::fs::write(path, content).expect("blob file");
    sqlx::query("INSERT INTO blobs (hash, size, media_type, created_at) VALUES (?, ?, 'audio', ?)")
        .bind(hash)
        .bind(content.len() as i64)
        .bind(lethe_server::models::now_rfc3339())
        .execute(state.db.pool())
        .await
        .expect("blob row");
}

#[tokio::test]
async fn delete_then_restore_keeps_history_and_does_not_rebuild_playlists() {
    let (state, _dir, token) = fixture().await;
    let track_id = Uuid::new_v4();
    let playlist_id = Uuid::new_v4();
    let item_id = Uuid::new_v4();
    let blob = "a".repeat(64);
    insert_blob(&state, &blob, b"four").await;

    let created = push(
        &state,
        &token,
        json!([track_mutation("create", track_id, 0, "Doomed", &blob)]),
    )
    .await;
    assert_eq!(created["results"][0]["revision"], 1);

    let playlist = push(
        &state,
        &token,
        json!([{
            "mutation_id": "create-playlist",
            "entity_type": "playlist",
            "entity_id": playlist_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": {
                "name": "Mix",
                "description": null,
                "items": [{
                    "id": item_id.to_string(),
                    "track_id": track_id.to_string(),
                    "position": 0.0,
                }],
            },
        }]),
    )
    .await;
    assert_eq!(playlist["results"][0]["revision"], 2);

    let played = push(
        &state,
        &token,
        json!([{
            "mutation_id": "play",
            "entity_type": "play_event",
            "entity_id": Uuid::new_v4().to_string(),
            "op": "upsert",
            "base_revision": null,
            "payload": {
                "track_id": track_id.to_string(),
                "device_id": Uuid::new_v4().to_string(),
                "played_at": "2026-01-01T00:00:00Z",
                "offset_minutes": 0,
                "duration_ms": 180_000,
                "listened_ms": 180_000,
                "completed": true,
                "skipped": false,
                "title_snapshot": "Doomed",
                "artist_snapshot": "Artist",
                "album_snapshot": "Album",
                "genre_snapshot": "Rock",
                "artwork_hash_snapshot": null,
            },
        }]),
    )
    .await;
    assert_eq!(played["results"][0]["status"], "applied");

    let deleted = push(
        &state,
        &token,
        json!([op_mutation(track_id, "delete", 1, "delete")]),
    )
    .await;
    assert_eq!(deleted["results"][0]["revision"], 4);

    let (live_tracks, live_items, trash, blob_deleted): (i64, i64, i64, Option<String>) =
        sqlx::query_as(
            "SELECT (SELECT COUNT(*) FROM tracks WHERE deleted_at IS NULL), \
                (SELECT COUNT(*) FROM playlist_items WHERE track_id = ?), \
                (SELECT COUNT(*) FROM blob_trash WHERE hash = ?), \
                (SELECT deleted_at FROM blobs WHERE hash = ?)",
        )
        .bind(track_id.to_string())
        .bind(&blob)
        .bind(&blob)
        .fetch_one(state.db.pool())
        .await
        .expect("delete state");
    assert_eq!(live_tracks, 0);
    assert_eq!(live_items, 0);
    assert_eq!(trash, 1);
    assert!(blob_deleted.is_some());

    let events_before: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM play_events")
        .fetch_one(state.db.pool())
        .await
        .expect("events");
    assert_eq!(events_before, 1);

    let restored = push(
        &state,
        &token,
        json!([op_mutation(track_id, "restore", 4, "restore")]),
    )
    .await;
    assert_eq!(restored["results"][0]["status"], "applied");
    assert_eq!(restored["results"][0]["revision"], 6);

    let page = pull(&state, &token, 5).await;
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 1);
    assert_eq!(changes[0]["deleted"], false);
    assert_eq!(changes[0]["revision"], 6);
    assert_eq!(changes[0]["track"]["title"], "Doomed");

    let (live_tracks, live_items, trash, blob_deleted): (i64, i64, i64, Option<String>) =
        sqlx::query_as(
            "SELECT (SELECT COUNT(*) FROM tracks WHERE deleted_at IS NULL), \
                (SELECT COUNT(*) FROM playlist_items WHERE track_id = ?), \
                (SELECT COUNT(*) FROM blob_trash WHERE hash = ?), \
                (SELECT deleted_at FROM blobs WHERE hash = ?)",
        )
        .bind(track_id.to_string())
        .bind(&blob)
        .bind(&blob)
        .fetch_one(state.db.pool())
        .await
        .expect("restore state");
    assert_eq!(live_tracks, 1);
    assert_eq!(live_items, 0);
    assert_eq!(trash, 0);
    assert!(blob_deleted.is_none());

    let events_after: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM play_events")
        .fetch_one(state.db.pool())
        .await
        .expect("events");
    assert_eq!(events_after, 1);

    let playlist_items: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM playlist_items WHERE playlist_id = ?")
            .bind(playlist_id.to_string())
            .fetch_one(state.db.pool())
            .await
            .expect("playlist items");
    assert_eq!(playlist_items, 0);
}

#[tokio::test]
async fn restore_with_a_stale_revision_conflicts_and_keeps_the_tombstone() {
    let (state, _dir, token) = fixture().await;
    let track_id = Uuid::new_v4();
    let blob = "b".repeat(64);
    insert_blob(&state, &blob, b"four").await;

    push(
        &state,
        &token,
        json!([track_mutation("create", track_id, 0, "Song", &blob)]),
    )
    .await;
    push(
        &state,
        &token,
        json!([op_mutation(track_id, "delete", 1, "delete")]),
    )
    .await;

    let stale = push(
        &state,
        &token,
        json!([op_mutation(track_id, "restore", 1, "stale-restore")]),
    )
    .await;
    assert_eq!(stale["results"][0]["status"], "conflict");
    assert_eq!(stale["results"][0]["current"]["deleted"], true);

    let deleted_at: Option<String> =
        sqlx::query_scalar("SELECT deleted_at FROM tracks WHERE id = ?")
            .bind(track_id.to_string())
            .fetch_one(state.db.pool())
            .await
            .expect("track");
    assert!(deleted_at.is_some());
    let trash: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blob_trash WHERE hash = ?")
        .bind(&blob)
        .fetch_one(state.db.pool())
        .await
        .expect("trash");
    assert_eq!(trash, 1);
}

#[tokio::test]
async fn restoring_a_live_track_is_idempotent() {
    let (state, _dir, token) = fixture().await;
    let track_id = Uuid::new_v4();
    let blob = "c".repeat(64);
    insert_blob(&state, &blob, b"four").await;
    push(
        &state,
        &token,
        json!([track_mutation("create", track_id, 0, "Song", &blob)]),
    )
    .await;

    let restored = push(
        &state,
        &token,
        json!([op_mutation(track_id, "restore", 1, "restore-live")]),
    )
    .await;
    assert_eq!(restored["results"][0]["status"], "applied");
    assert_eq!(restored["results"][0]["revision"], 1);

    let revisions: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM revisions")
        .fetch_one(state.db.pool())
        .await
        .expect("revisions");
    assert_eq!(revisions, 1);
}
