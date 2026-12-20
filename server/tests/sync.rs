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

async fn fixture() -> (AppState, TempDir, String, String, Uuid) {
    let dir = tempfile::tempdir().expect("temp dir");
    let vars = vec![(
        "LETHE_DATA_DIR".to_string(),
        dir.path().to_string_lossy().into_owned(),
    )];
    let config = Config::from_vars(vars).expect("config");
    let state = AppState::new(config).await.expect("state");

    let (_, token_a) = mint_token(&state.db, "Device A").await.expect("token A");
    let (device_b, token_b) = mint_token(&state.db, "Device B").await.expect("token B");

    (state, dir, token_a, token_b, device_b.id)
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

async fn pull(state: &AppState, token: &str, cursor: i64, limit: i64) -> (StatusCode, Value) {
    call(
        state,
        Method::GET,
        &format!("/api/v1/sync?cursor={cursor}&limit={limit}"),
        token,
        None,
    )
    .await
}

fn track_payload(title: &str) -> Value {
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
        "file_size": 12_345,
        "blob_hash": null,
        "artwork_hash": null,
        "favourite": false,
    })
}

fn track_mutation(mutation_id: &str, id: Uuid, base: i64, title: &str) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": "track",
        "entity_id": id.to_string(),
        "op": "upsert",
        "base_revision": base,
        "payload": track_payload(title),
    })
}

fn playlist_payload(name: &str, items: &[(Uuid, Uuid, f64)]) -> Value {
    let items: Vec<Value> = items
        .iter()
        .map(|(id, track_id, position)| {
            json!({
                "id": id.to_string(),
                "track_id": track_id.to_string(),
                "position": position,
            })
        })
        .collect();
    json!({
        "name": name,
        "description": null,
        "items": items,
    })
}

fn playlist_mutation(mutation_id: &str, id: Uuid, base: Option<i64>, payload: Value) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": "playlist",
        "entity_id": id.to_string(),
        "op": "upsert",
        "base_revision": base,
        "payload": payload,
    })
}

fn op_mutation(mutation_id: &str, entity_type: &str, id: Uuid, op: &str, base: i64) -> Value {
    json!({
        "mutation_id": mutation_id,
        "entity_type": entity_type,
        "entity_id": id.to_string(),
        "op": op,
        "base_revision": base,
        "payload": null,
    })
}

fn result(body: &Value, index: usize) -> &Value {
    &body["results"][index]
}

#[tokio::test]
async fn device_a_pushes_track_and_device_b_pulls_it() {
    let (state, _dir, token_a, token_b, device_b) = fixture().await;
    let track_id = Uuid::new_v4();

    let body = push(
        &state,
        &token_a,
        json!([track_mutation("create-1", track_id, 0, "First Light")]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 1);

    let (status, page) = pull(&state, &token_b, 0, 500).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["next_cursor"], 1);
    assert_eq!(page["has_more"], false);

    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 1);
    assert_eq!(changes[0]["entity_type"], "track");
    assert_eq!(changes[0]["entity_id"], track_id.to_string());
    assert_eq!(changes[0]["deleted"], false);
    assert_eq!(changes[0]["revision"], 1);
    assert_eq!(changes[0]["track"]["title"], "First Light");
    assert_eq!(changes[0]["track"]["duration_ms"], 180_000);

    let last_pull: Option<i64> =
        sqlx::query_scalar("SELECT last_pull_revision FROM devices WHERE id = ?")
            .bind(device_b.to_string())
            .fetch_one(state.db.pool())
            .await
            .expect("last pull");
    assert_eq!(last_pull, Some(1));
}

#[tokio::test]
async fn favourite_round_trips_and_old_payloads_still_apply() {
    let (state, _dir, token_a, token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();
    let mut payload = track_payload("Favourite Song");
    payload["favourite"] = json!(true);

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-favourite",
            "entity_type": "track",
            "entity_id": track_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");

    let (status, page) = pull(&state, &token_b, 0, 500).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["changes"][0]["track"]["favourite"], true);

    // An app build from before schema 2 omits the field entirely.
    let older_track = Uuid::new_v4();
    let mut older_payload = track_payload("Old Client");
    older_payload
        .as_object_mut()
        .expect("object")
        .remove("favourite");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-older",
            "entity_type": "track",
            "entity_id": older_track.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": older_payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");

    let (status, page) = pull(&state, &token_b, 1, 500).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["changes"][0]["track"]["favourite"], false);
}

#[tokio::test]
async fn stale_base_revision_returns_conflict_with_server_record() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();

    let body = push(
        &state,
        &token_a,
        json!([track_mutation("create-1", track_id, 0, "Original")]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");

    let body = push(
        &state,
        &token_a,
        json!([track_mutation("update-stale", track_id, 5, "Stale Edit")]),
    )
    .await;
    assert_eq!(body["results"].as_array().expect("results").len(), 1);
    assert_eq!(result(&body, 0)["status"], "conflict");
    assert_eq!(result(&body, 0)["revision"], 1);
    assert_eq!(result(&body, 0)["current"]["revision"], 1);
    assert_eq!(result(&body, 0)["current"]["track"]["title"], "Original");

    let body = push(
        &state,
        &token_a,
        json!([track_mutation("update-ok", track_id, 1, "Current Edit")]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 2);
}

#[tokio::test]
async fn duplicate_mutation_id_is_idempotent() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();

    let mutation = track_mutation("same-mutation", track_id, 0, "Kept");
    let first = push(&state, &token_a, json!([mutation.clone()])).await;
    assert_eq!(result(&first, 0)["status"], "applied");
    assert_eq!(result(&first, 0)["revision"], 1);

    let retry = track_mutation("same-mutation", track_id, 0, "Not Applied");
    let second = push(&state, &token_a, json!([retry])).await;
    assert_eq!(result(&second, 0)["status"], "applied");
    assert_eq!(result(&second, 0)["revision"], 1);

    let title: String = sqlx::query_scalar("SELECT title FROM tracks WHERE id = ?")
        .bind(track_id.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("title");
    assert_eq!(title, "Kept");

    let revisions: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM revisions")
        .fetch_one(state.db.pool())
        .await
        .expect("revisions");
    assert_eq!(revisions, 1);
}

#[tokio::test]
async fn delete_returns_tombstone_and_removes_playlist_items_then_restore_returns_record() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();
    let playlist_id = Uuid::new_v4();
    let item_id = Uuid::new_v4();
    let blob_hash = "a".repeat(64);

    let mut payload = track_payload("Doomed");
    payload["blob_hash"] = json!(blob_hash);
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-track",
            "entity_type": "track",
            "entity_id": track_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 1);

    let body = push(
        &state,
        &token_a,
        json!([playlist_mutation(
            "create-playlist",
            playlist_id,
            None,
            playlist_payload("List", &[(item_id, track_id, 0.0)]),
        )]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 2);

    let body = push(
        &state,
        &token_a,
        json!([op_mutation("delete-track", "track", track_id, "delete", 1)]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 3);

    let (status, page) = pull(&state, &token_a, 1, 500).await;
    assert_eq!(status, StatusCode::OK);
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 2);

    assert_eq!(changes[0]["entity_type"], "track");
    assert_eq!(changes[0]["revision"], 3);
    assert_eq!(changes[0]["deleted"], true);
    assert!(changes[0].get("track").is_none());

    assert_eq!(changes[1]["entity_type"], "playlist");
    assert_eq!(changes[1]["revision"], 4);
    assert_eq!(changes[1]["deleted"], false);
    assert_eq!(changes[1]["playlist"]["items"], json!([]));

    let trashed: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blob_trash WHERE hash = ?")
        .bind(&blob_hash)
        .fetch_one(state.db.pool())
        .await
        .expect("trash");
    assert_eq!(trashed, 1);

    let body = push(
        &state,
        &token_a,
        json!([op_mutation(
            "restore-track",
            "track",
            track_id,
            "restore",
            3
        )]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 5);

    let (status, page) = pull(&state, &token_a, 4, 500).await;
    assert_eq!(status, StatusCode::OK);
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 1);
    assert_eq!(changes[0]["entity_type"], "track");
    assert_eq!(changes[0]["revision"], 5);
    assert_eq!(changes[0]["deleted"], false);
    assert_eq!(changes[0]["track"]["title"], "Doomed");

    let items: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM playlist_items")
        .fetch_one(state.db.pool())
        .await
        .expect("items");
    assert_eq!(items, 0);
    let trashed: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blob_trash WHERE hash = ?")
        .bind(&blob_hash)
        .fetch_one(state.db.pool())
        .await
        .expect("trash");
    assert_eq!(trashed, 0);
}

#[tokio::test]
async fn playlist_order_conflict_returns_one_playlist_conflict() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let first_track = Uuid::new_v4();
    let second_track = Uuid::new_v4();
    let playlist_id = Uuid::new_v4();
    let first_item = Uuid::new_v4();
    let second_item = Uuid::new_v4();

    push(
        &state,
        &token_a,
        json!([
            track_mutation("track-1", first_track, 0, "One"),
            track_mutation("track-2", second_track, 0, "Two"),
        ]),
    )
    .await;

    let body = push(
        &state,
        &token_a,
        json!([playlist_mutation(
            "playlist-create",
            playlist_id,
            None,
            playlist_payload(
                "Ordered",
                &[
                    (first_item, first_track, 0.0),
                    (second_item, second_track, 1.0),
                ],
            ),
        )]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 3);

    let body = push(
        &state,
        &token_a,
        json!([playlist_mutation(
            "playlist-reorder",
            playlist_id,
            Some(3),
            playlist_payload(
                "Server Order",
                &[
                    (second_item, second_track, 0.0),
                    (first_item, first_track, 1.0),
                ],
            ),
        )]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 4);

    let body = push(
        &state,
        &token_a,
        json!([playlist_mutation(
            "playlist-stale-reorder",
            playlist_id,
            Some(3),
            playlist_payload(
                "Stale Order",
                &[
                    (first_item, first_track, 0.0),
                    (second_item, second_track, 1.0),
                ],
            ),
        )]),
    )
    .await;
    assert_eq!(body["results"].as_array().expect("results").len(), 1);
    assert_eq!(result(&body, 0)["status"], "conflict");
    assert_eq!(result(&body, 0)["current"]["revision"], 4);
    assert_eq!(
        result(&body, 0)["current"]["playlist"]["name"],
        "Server Order"
    );
    assert_eq!(
        result(&body, 0)["current"]["playlist"]["items"][0]["id"],
        second_item.to_string()
    );
}

#[tokio::test]
async fn play_events_are_deduped_by_entity_id() {
    let (state, _dir, token_a, _token_b, device_b) = fixture().await;
    let track_id = Uuid::new_v4();
    let event_id = Uuid::new_v4();

    push(
        &state,
        &token_a,
        json!([track_mutation("track-1", track_id, 0, "Played")]),
    )
    .await;

    let event_payload = json!({
        "track_id": track_id.to_string(),
        "device_id": device_b.to_string(),
        "played_at": "2026-12-07T10:00:00Z",
        "offset_minutes": 0,
        "duration_ms": 180_000,
        "listened_ms": 120_000,
        "completed": false,
        "skipped": false,
        "title_snapshot": "Played",
        "artist_snapshot": "Artist",
        "album_snapshot": "Album",
        "genre_snapshot": "Rock",
        "artwork_hash_snapshot": null,
    });

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "event-1",
            "entity_type": "play_event",
            "entity_id": event_id.to_string(),
            "op": "upsert",
            "payload": event_payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 2);

    let mut changed = event_payload.clone();
    changed["title_snapshot"] = json!("Different");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "event-2",
            "entity_type": "play_event",
            "entity_id": event_id.to_string(),
            "op": "upsert",
            "payload": changed,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 2);

    let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM play_events")
        .fetch_one(state.db.pool())
        .await
        .expect("events");
    assert_eq!(count, 1);
    let title: String = sqlx::query_scalar("SELECT title_snapshot FROM play_events")
        .fetch_one(state.db.pool())
        .await
        .expect("title");
    assert_eq!(title, "Played");
}

#[tokio::test]
async fn invalid_ids_and_hashes_are_rejected_before_writing() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "bad-id",
            "entity_type": "track",
            "entity_id": "not-a-uuid",
            "op": "upsert",
            "base_revision": 0,
            "payload": track_payload("Nope"),
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "error");
    assert!(
        result(&body, 0)["error"]
            .as_str()
            .expect("error")
            .contains("UUID")
    );

    let mut payload = track_payload("Bad Hash");
    payload["blob_hash"] = json!("A".repeat(64));
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "bad-hash",
            "entity_type": "track",
            "entity_id": Uuid::new_v4().to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "error");
    assert!(
        result(&body, 0)["error"]
            .as_str()
            .expect("error")
            .contains("blob_hash")
    );

    let tracks: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM tracks")
        .fetch_one(state.db.pool())
        .await
        .expect("tracks");
    assert_eq!(tracks, 0);
    let revisions: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM revisions")
        .fetch_one(state.db.pool())
        .await
        .expect("revisions");
    assert_eq!(revisions, 0);
}

#[tokio::test]
async fn pull_pages_are_ordered_and_report_more_changes() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let ids: Vec<Uuid> = (0..3).map(|_| Uuid::new_v4()).collect();

    let mutations: Vec<Value> = ids
        .iter()
        .enumerate()
        .map(|(index, id)| track_mutation(&format!("track-{index}"), *id, 0, &format!("T{index}")))
        .collect();
    let body = push(&state, &token_a, json!(mutations)).await;
    assert_eq!(body["results"].as_array().expect("results").len(), 3);

    let (status, page) = pull(&state, &token_a, 0, 2).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["has_more"], true);
    assert_eq!(page["next_cursor"], 2);
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 2);
    assert_eq!(changes[0]["entity_id"], ids[0].to_string());
    assert_eq!(changes[1]["entity_id"], ids[1].to_string());

    let (status, page) = pull(&state, &token_a, 2, 2).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["has_more"], false);
    assert_eq!(page["next_cursor"], 3);
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 1);
    assert_eq!(changes[0]["entity_id"], ids[2].to_string());
}

#[tokio::test]
async fn oversized_push_body_is_rejected() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let body = json!({
        "mutations": [{
            "mutation_id": "huge",
            "entity_type": "track",
            "entity_id": Uuid::new_v4().to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": { "comment": "x".repeat(5 * 1024 * 1024) },
        }]
    });

    let (status, _) = call(
        &state,
        Method::POST,
        "/api/v1/sync/push",
        &token_a,
        Some(body),
    )
    .await;
    assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);
}

#[tokio::test]
async fn merge_folds_metadata_audio_history_and_playlists_into_the_survivor() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let survivor_id = Uuid::new_v4();
    let loser_id = Uuid::new_v4();
    let playlist_id = Uuid::new_v4();
    let survivor_item = Uuid::new_v4();
    let loser_item = Uuid::new_v4();
    let survivor_blob = "a".repeat(64);
    let loser_blob = "b".repeat(64);

    let mut survivor_payload = track_payload("Survivor");
    survivor_payload["blob_hash"] = json!(survivor_blob);
    survivor_payload["file_size"] = json!(1_000);
    survivor_payload["favourite"] = json!(true);
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-survivor",
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": survivor_payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 1);

    let mut loser_payload = track_payload("Loser");
    loser_payload["blob_hash"] = json!(loser_blob);
    loser_payload["file_size"] = json!(2_000);
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-loser",
            "entity_type": "track",
            "entity_id": loser_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": loser_payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 2);

    let body = push(
        &state,
        &token_a,
        json!([playlist_mutation(
            "create-playlist",
            playlist_id,
            None,
            playlist_payload(
                "Both",
                &[
                    (survivor_item, survivor_id, 0.0),
                    (loser_item, loser_id, 1.0)
                ],
            ),
        )]),
    )
    .await;
    assert_eq!(result(&body, 0)["revision"], 3);

    sqlx::query(
        "INSERT INTO play_events (id, track_id, device_id, played_at, offset_minutes, \
         duration_ms, listened_ms, completed, skipped, title_snapshot, artist_snapshot, \
         album_snapshot, genre_snapshot, artwork_hash_snapshot, created_at, revision) \
         VALUES (?, ?, ?, ?, 0, 1000, 1000, 1, 0, 'Loser', 'Artist', 'Album', NULL, NULL, ?, 0)",
    )
    .bind(Uuid::new_v4().to_string())
    .bind(loser_id.to_string())
    .bind(Uuid::new_v4().to_string())
    .bind("2026-01-01T00:00:00Z")
    .bind("2026-01-01T00:00:00Z")
    .execute(state.db.pool())
    .await
    .expect("play event");

    let mut resolved = track_payload("Loser");
    resolved["blob_hash"] = json!(loser_blob);
    resolved["file_size"] = json!(2_000);
    resolved["favourite"] = json!(true);
    let mutation_id = "merge-tracks";
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": mutation_id,
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "merge",
            "base_revision": 1,
            "payload": {
                "loser_id": loser_id.to_string(),
                "loser_revision": 2,
                "track": resolved,
            },
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 4);

    let title: String = sqlx::query_scalar("SELECT title FROM tracks WHERE id = ?")
        .bind(survivor_id.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("survivor");
    assert_eq!(title, "Loser");
    let blob: String = sqlx::query_scalar("SELECT blob_hash FROM tracks WHERE id = ?")
        .bind(survivor_id.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("blob");
    assert_eq!(blob, loser_blob);
    let loser_deleted: Option<String> =
        sqlx::query_scalar("SELECT deleted_at FROM tracks WHERE id = ?")
            .bind(loser_id.to_string())
            .fetch_one(state.db.pool())
            .await
            .expect("loser");
    assert!(loser_deleted.is_some());

    let item_tracks: Vec<String> = sqlx::query_scalar(
        "SELECT track_id FROM playlist_items WHERE playlist_id = ? ORDER BY position",
    )
    .bind(playlist_id.to_string())
    .fetch_all(state.db.pool())
    .await
    .expect("items");
    assert_eq!(
        item_tracks,
        vec![survivor_id.to_string(), survivor_id.to_string()]
    );
    let items: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM playlist_items")
        .fetch_one(state.db.pool())
        .await
        .expect("item count");
    assert_eq!(items, 2);

    let event_track: String = sqlx::query_scalar("SELECT track_id FROM play_events LIMIT 1")
        .fetch_one(state.db.pool())
        .await
        .expect("event");
    assert_eq!(event_track, survivor_id.to_string());

    let trashed: Vec<String> = sqlx::query_scalar("SELECT hash FROM blob_trash")
        .fetch_all(state.db.pool())
        .await
        .expect("trash");
    assert_eq!(trashed, vec![survivor_blob]);

    let (status, page) = pull(&state, &token_a, 3, 500).await;
    assert_eq!(status, StatusCode::OK);
    let changes = page["changes"].as_array().expect("changes");
    assert_eq!(changes.len(), 3);
    assert_eq!(changes[0]["entity_type"], "track");
    assert_eq!(changes[0]["entity_id"], survivor_id.to_string());
    assert_eq!(changes[0]["revision"], 4);
    assert_eq!(changes[0]["track"]["title"], "Loser");
    assert_eq!(changes[0]["track"]["favourite"], true);
    assert_eq!(changes[1]["entity_type"], "track");
    assert_eq!(changes[1]["entity_id"], loser_id.to_string());
    assert_eq!(changes[1]["revision"], 5);
    assert_eq!(changes[1]["deleted"], true);
    assert_eq!(changes[2]["entity_type"], "playlist");
    assert_eq!(changes[2]["revision"], 6);
    assert_eq!(
        changes[2]["playlist"]["items"][1]["track_id"],
        survivor_id.to_string()
    );

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": mutation_id,
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "merge",
            "base_revision": 1,
            "payload": {
                "loser_id": loser_id.to_string(),
                "loser_revision": 2,
                "track": resolved,
            },
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    assert_eq!(result(&body, 0)["revision"], 4);

    let mut stale_resolved = track_payload("Stale");
    stale_resolved["blob_hash"] = json!(loser_blob);
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "merge-again",
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "merge",
            "base_revision": 1,
            "payload": {
                "loser_id": loser_id.to_string(),
                "loser_revision": 2,
                "track": stale_resolved,
            },
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "conflict");
    assert_eq!(result(&body, 0)["current"]["revision"], 4);
}

#[tokio::test]
async fn youtube_id_round_trips_through_upsert_and_pull() {
    let (state, _dir, token_a, token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();
    let mut payload = track_payload("YouTube Track");
    payload["youtube_id"] = json!("dQw4w9WgXcQ");

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-youtube",
            "entity_type": "track",
            "entity_id": track_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");

    let (status, page) = pull(&state, &token_b, 0, 500).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(page["changes"][0]["track"]["youtube_id"], "dQw4w9WgXcQ");
}

#[tokio::test]
async fn older_payload_without_youtube_id_preserves_stored_value() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let track_id = Uuid::new_v4();
    let mut payload = track_payload("Original");
    payload["youtube_id"] = json!("keep-this-id");

    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-with-id",
            "entity_type": "track",
            "entity_id": track_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload,
        }]),
    )
    .await;
    let revision = result(&body, 0)["revision"].as_i64().expect("revision");

    let mut older = track_payload("Updated By Older Client");
    older.as_object_mut().expect("object").remove("youtube_id");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "older-update",
            "entity_type": "track",
            "entity_id": track_id.to_string(),
            "op": "upsert",
            "base_revision": revision,
            "payload": older,
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");

    let (status, page) = pull(&state, &token_b, 0, 500).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        page["changes"][0]["track"]["title"],
        "Updated By Older Client"
    );
    assert_eq!(page["changes"][0]["track"]["youtube_id"], "keep-this-id");
}

#[tokio::test]
async fn merge_carries_and_preserves_youtube_id() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let survivor_id = Uuid::new_v4();
    let loser_id = Uuid::new_v4();
    let survivor_blob = "a".repeat(64);
    let loser_blob = "b".repeat(64);

    let mut survivor_payload = track_payload("Survivor");
    survivor_payload["blob_hash"] = json!(survivor_blob);
    survivor_payload["youtube_id"] = json!("older-id");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-survivor-yt",
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": survivor_payload,
        }]),
    )
    .await;
    let survivor_rev = result(&body, 0)["revision"].as_i64().expect("survivor rev");

    let mut loser_payload = track_payload("Loser");
    loser_payload["blob_hash"] = json!(loser_blob);
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-loser-yt",
            "entity_type": "track",
            "entity_id": loser_id.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": loser_payload,
        }]),
    )
    .await;
    let loser_rev = result(&body, 0)["revision"].as_i64().expect("loser rev");

    let mut resolved = track_payload("Merged");
    resolved["blob_hash"] = json!(loser_blob);
    resolved["youtube_id"] = json!("merged-id");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "merge-yt",
            "entity_type": "track",
            "entity_id": survivor_id.to_string(),
            "op": "merge",
            "base_revision": survivor_rev,
            "payload": {
                "loser_id": loser_id.to_string(),
                "loser_revision": loser_rev,
                "track": resolved,
            },
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    let stored: String = sqlx::query_scalar("SELECT youtube_id FROM tracks WHERE id = ?")
        .bind(survivor_id.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("stored youtube_id");
    assert_eq!(stored, "merged-id");

    let survivor2 = Uuid::new_v4();
    let loser2 = Uuid::new_v4();
    let mut payload2 = track_payload("Survivor 2");
    payload2["blob_hash"] = json!("c".repeat(64));
    payload2["youtube_id"] = json!("preserve-me");
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-survivor-2",
            "entity_type": "track",
            "entity_id": survivor2.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload2,
        }]),
    )
    .await;
    let survivor2_rev = result(&body, 0)["revision"]
        .as_i64()
        .expect("survivor2 rev");

    let mut payload3 = track_payload("Loser 2");
    payload3["blob_hash"] = json!("d".repeat(64));
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "create-loser-2",
            "entity_type": "track",
            "entity_id": loser2.to_string(),
            "op": "upsert",
            "base_revision": 0,
            "payload": payload3,
        }]),
    )
    .await;
    let loser2_rev = result(&body, 0)["revision"].as_i64().expect("loser2 rev");

    let mut resolved2 = track_payload("Merged 2");
    resolved2["blob_hash"] = json!("d".repeat(64));
    let body = push(
        &state,
        &token_a,
        json!([{
            "mutation_id": "merge-yt-preserve",
            "entity_type": "track",
            "entity_id": survivor2.to_string(),
            "op": "merge",
            "base_revision": survivor2_rev,
            "payload": {
                "loser_id": loser2.to_string(),
                "loser_revision": loser2_rev,
                "track": resolved2,
            },
        }]),
    )
    .await;
    assert_eq!(result(&body, 0)["status"], "applied");
    let preserved: String = sqlx::query_scalar("SELECT youtube_id FROM tracks WHERE id = ?")
        .bind(survivor2.to_string())
        .fetch_one(state.db.pool())
        .await
        .expect("preserved youtube_id");
    assert_eq!(preserved, "preserve-me");
}

#[tokio::test]
async fn invalid_youtube_ids_are_rejected_before_writing() {
    let (state, _dir, token_a, _token_b, _device_b) = fixture().await;
    let invalid_values = [
        json!(""),
        json!("   "),
        json!("a".repeat(65)),
        json!("bad id"),
        json!("bad/id"),
    ];

    for (index, value) in invalid_values.into_iter().enumerate() {
        let mut payload = track_payload("Invalid YouTube ID");
        payload["youtube_id"] = value;
        let body = push(
            &state,
            &token_a,
            json!([{
                "mutation_id": format!("bad-youtube-{index}"),
                "entity_type": "track",
                "entity_id": Uuid::new_v4().to_string(),
                "op": "upsert",
                "base_revision": 0,
                "payload": payload,
            }]),
        )
        .await;
        assert_eq!(result(&body, 0)["status"], "error");
        assert!(
            result(&body, 0)["error"]
                .as_str()
                .expect("error")
                .contains("youtube_id")
        );
    }

    let tracks: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM tracks")
        .fetch_one(state.db.pool())
        .await
        .expect("tracks");
    assert_eq!(tracks, 0);
    let revisions: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM revisions")
        .fetch_one(state.db.pool())
        .await
        .expect("revisions");
    assert_eq!(revisions, 0);
}
