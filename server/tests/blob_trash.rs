use axum::body::Body;
use axum::http::header::{AUTHORIZATION, CONTENT_TYPE};
use axum::http::{Method, Request, StatusCode};
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::mint_token;
use lethe_server::config::Config;
use lethe_server::gc;
use lethe_server::models::now_rfc3339;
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

fn track_mutation(mutation_id: &str, id: Uuid, base: i64, title: &str, blob_hash: &str) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": "track",
        "entity_id": id.to_string(),
        "op": "upsert",
        "base_revision": base,
        "payload": track_payload(title, blob_hash),
    })
}

fn write_blob_file(state: &AppState, hash: &str, content: &[u8]) {
    let path = state.blobs.path_for(hash);
    std::fs::create_dir_all(path.parent().expect("parent")).expect("blob dir");
    std::fs::write(path, content).expect("blob file");
}

async fn insert_blob(state: &AppState, hash: &str, size: i64, created_at: &str) {
    sqlx::query("INSERT INTO blobs (hash, size, media_type, created_at) VALUES (?, ?, 'audio', ?)")
        .bind(hash)
        .bind(size)
        .bind(created_at)
        .execute(state.db.pool())
        .await
        .expect("blob row");
}

async fn trash_row(state: &AppState, hash: &str) -> Option<(String, String)> {
    sqlx::query_as::<_, (String, String)>(
        "SELECT reason, purge_after FROM blob_trash WHERE hash = ?",
    )
    .bind(hash)
    .fetch_optional(state.db.pool())
    .await
    .expect("trash row")
}

async fn blob_row(state: &AppState, hash: &str) -> Option<Option<String>> {
    sqlx::query_scalar::<_, Option<String>>("SELECT deleted_at FROM blobs WHERE hash = ?")
        .bind(hash)
        .fetch_optional(state.db.pool())
        .await
        .expect("blob row")
}

async fn track_blob_hash(state: &AppState, id: Uuid) -> String {
    sqlx::query_scalar("SELECT blob_hash FROM tracks WHERE id = ?")
        .bind(id.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("track")
}

#[tokio::test]
async fn changing_the_blob_hash_trashes_the_previous_blob() {
    let (state, _dir, token) = fixture().await;
    let old_hash = "a".repeat(64);
    let new_hash = "b".repeat(64);
    let now = now_rfc3339();
    write_blob_file(&state, &old_hash, b"old!");
    insert_blob(&state, &old_hash, 4, &now).await;
    write_blob_file(&state, &new_hash, b"new!");
    insert_blob(&state, &new_hash, 4, &now).await;

    let track_id = Uuid::new_v4();
    let created = push(
        &state,
        &token,
        json!([track_mutation("create", track_id, 0, "Song", &old_hash)]),
    )
    .await;
    assert_eq!(created["results"][0]["revision"], 1);
    assert!(trash_row(&state, &old_hash).await.is_none());

    // An unchanged blob hash is not a rewrite.
    let unchanged = push(
        &state,
        &token,
        json!([track_mutation("same", track_id, 1, "Song", &old_hash)]),
    )
    .await;
    assert_eq!(unchanged["results"][0]["revision"], 2);
    assert!(trash_row(&state, &old_hash).await.is_none());

    let rewritten = push(
        &state,
        &token,
        json!([track_mutation("rewrite", track_id, 2, "Song", &new_hash)]),
    )
    .await;
    assert_eq!(rewritten["results"][0]["revision"], 3);
    assert_eq!(track_blob_hash(&state, track_id).await, new_hash);

    let (reason, purge_after) = trash_row(&state, &old_hash).await.expect("trash row");
    assert_eq!(reason, "tag_rewrite");
    assert!(purge_after > now, "{purge_after} should be after {now}");
    assert!(matches!(blob_row(&state, &old_hash).await, Some(Some(_))));
    assert!(matches!(blob_row(&state, &new_hash).await, Some(None)));

    // A fresh trash entry survives the purge window.
    let counts = gc::purge(&state.db, &state.blobs, &now_rfc3339(), 30)
        .await
        .expect("purge");
    assert_eq!(counts.trash, 0);
    assert!(state.blobs.path_for(&old_hash).exists());
}

#[tokio::test]
async fn a_referenced_previous_blob_is_never_trashed_or_purged() {
    let (state, _dir, token) = fixture().await;
    let shared_hash = "c".repeat(64);
    let replacement_hash = "d".repeat(64);
    let now = now_rfc3339();
    write_blob_file(&state, &shared_hash, b"shared");
    insert_blob(&state, &shared_hash, 6, "2000-01-01T00:00:00Z").await;
    write_blob_file(&state, &replacement_hash, b"fresh!");
    insert_blob(&state, &replacement_hash, 6, &now).await;

    let first = Uuid::new_v4();
    let second = Uuid::new_v4();
    push(
        &state,
        &token,
        json!([
            track_mutation("first", first, 0, "First", &shared_hash),
            track_mutation("second", second, 0, "Second", &shared_hash),
        ]),
    )
    .await;

    let rewritten = push(
        &state,
        &token,
        json!([track_mutation(
            "rewrite",
            first,
            1,
            "First",
            &replacement_hash
        )]),
    )
    .await;
    assert_eq!(rewritten["results"][0]["revision"], 3);

    // The second track still points at the shared blob, so no trash row is
    // created and the blob remains live.
    assert!(trash_row(&state, &shared_hash).await.is_none());
    assert!(matches!(blob_row(&state, &shared_hash).await, Some(None)));

    // Even a stray trash row cannot remove content a live track still needs.
    sqlx::query(
        "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
         VALUES (?, 'tag_rewrite', '2000-01-01T00:00:00Z', '2000-01-02T00:00:00Z')",
    )
    .bind(&shared_hash)
    .execute(state.db.pool())
    .await
    .expect("stray trash");

    let counts = gc::purge(&state.db, &state.blobs, "2100-01-01T00:00:00Z", 30)
        .await
        .expect("purge");
    assert_eq!(counts.trash, 0);
    assert!(state.blobs.path_for(&shared_hash).exists());
    assert!(matches!(blob_row(&state, &shared_hash).await, Some(None)));
    assert!(trash_row(&state, &shared_hash).await.is_some());
}

#[tokio::test]
async fn an_unreferenced_trashed_blob_is_removed_after_the_window() {
    let (state, _dir, token) = fixture().await;
    let old_hash = "e".repeat(64);
    let new_hash = "f".repeat(64);
    let now = now_rfc3339();
    write_blob_file(&state, &old_hash, b"old!");
    insert_blob(&state, &old_hash, 4, &now).await;
    write_blob_file(&state, &new_hash, b"new!");
    insert_blob(&state, &new_hash, 4, &now).await;

    let track_id = Uuid::new_v4();
    push(
        &state,
        &token,
        json!([track_mutation("create", track_id, 0, "Song", &old_hash)]),
    )
    .await;
    push(
        &state,
        &token,
        json!([track_mutation("rewrite", track_id, 1, "Song", &new_hash)]),
    )
    .await;

    // Before the window expires the blob stays.
    let counts = gc::purge(&state.db, &state.blobs, &now_rfc3339(), 30)
        .await
        .expect("purge");
    assert_eq!(counts.trash, 0);
    assert!(state.blobs.path_for(&old_hash).exists());

    // After the window the unreferenced blob, its row and its trash row go.
    let counts = gc::purge(&state.db, &state.blobs, "2100-01-01T00:00:00Z", 30)
        .await
        .expect("purge");
    assert_eq!(counts.trash, 1);
    assert!(!state.blobs.path_for(&old_hash).exists());
    assert!(blob_row(&state, &old_hash).await.is_none());
    assert!(trash_row(&state, &old_hash).await.is_none());
    assert!(state.blobs.path_for(&new_hash).exists());
    assert!(matches!(blob_row(&state, &new_hash).await, Some(None)));
}
