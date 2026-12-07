use axum::body::Body;
use axum::http::header::{AUTHORIZATION, CONTENT_LENGTH, CONTENT_RANGE, ETAG, IF_RANGE, RANGE};
use axum::http::{HeaderMap, HeaderName, Method, Request, StatusCode};
use bytes::Bytes;
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::mint_token;
use lethe_server::config::Config;
use lethe_server::gc::purge_expired_uploads;
use lethe_server::models::now_rfc3339;
use lethe_server::state::AppState;
use serde_json::Value;
use sha2::{Digest, Sha256};
use tempfile::TempDir;
use tower::ServiceExt;

const UPLOAD_OFFSET: &str = "upload-offset";

async fn fixture(extra: &[(&str, &str)]) -> (AppState, TempDir, String) {
    let dir = tempfile::tempdir().expect("temp dir");
    let mut vars = vec![(
        "LETHE_DATA_DIR".to_string(),
        dir.path().to_string_lossy().into_owned(),
    )];
    for (key, value) in extra {
        vars.push(((*key).to_string(), (*value).to_string()));
    }
    let config = Config::from_vars(vars).expect("config");
    let state = AppState::new(config).await.expect("state");
    let (_, token) = mint_token(&state.db, "Test Device").await.expect("token");
    (state, dir, token)
}

async fn call(
    state: &AppState,
    method: Method,
    uri: &str,
    token: &str,
    headers: Vec<(HeaderName, String)>,
    body: Vec<u8>,
) -> (StatusCode, HeaderMap, Bytes) {
    let mut request = Request::builder()
        .method(method)
        .uri(uri)
        .header(AUTHORIZATION, format!("Bearer {token}"));
    for (name, value) in headers {
        request = request.header(name, value);
    }

    let response = app(state.clone())
        .oneshot(request.body(Body::from(body)).expect("request"))
        .await
        .expect("response");
    let status = response.status();
    let headers = response.headers().clone();
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    (status, headers, bytes)
}

async fn json_body(body: &Bytes) -> Value {
    serde_json::from_slice(body).expect("json body")
}

fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut hex = String::with_capacity(digest.len() * 2);
    for byte in digest {
        use std::fmt::Write;
        write!(&mut hex, "{byte:02x}").expect("hex");
    }
    hex
}

async fn start_upload(state: &AppState, token: &str, hash: &str) -> Value {
    let (status, _, body) = call(
        state,
        Method::POST,
        &format!("/api/v1/blobs/{hash}/uploads"),
        token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);
    json_body(&body).await
}

async fn append(
    state: &AppState,
    token: &str,
    upload_id: &str,
    offset: u64,
    chunk: &[u8],
) -> (StatusCode, HeaderMap, Value) {
    let (status, headers, body) = call(
        state,
        Method::PATCH,
        &format!("/api/v1/uploads/{upload_id}"),
        token,
        vec![(HeaderName::from_static(UPLOAD_OFFSET), offset.to_string())],
        chunk.to_vec(),
    )
    .await;
    (status, headers, json_body(&body).await)
}

async fn complete(state: &AppState, token: &str, upload_id: &str) -> (StatusCode, Value) {
    let (status, _, body) = call(
        state,
        Method::POST,
        &format!("/api/v1/uploads/{upload_id}/complete"),
        token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    (status, json_body(&body).await)
}

async fn publish(state: &AppState, token: &str, content: &[u8]) -> String {
    let hash = sha256_hex(content);
    let session = start_upload(state, token, &hash).await;
    let id = session["upload_id"].as_str().expect("upload id");
    let (status, _, body) = append(state, token, id, 0, content).await;
    assert_eq!(status, StatusCode::OK, "{body}");
    let (status, body) = complete(state, token, id).await;
    assert_eq!(status, StatusCode::CREATED, "{body}");
    hash
}

fn upload_count(state: &AppState) -> usize {
    std::fs::read_dir(state.blobs.uploads_dir())
        .expect("uploads dir")
        .count()
}

#[tokio::test]
async fn upload_resumes_publishes_and_downloads() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"the quick brown fox jumps over the lazy dog";
    let hash = sha256_hex(content);

    let session = start_upload(&state, &token, &hash).await;
    assert_eq!(session["offset"], 0);
    assert_eq!(session["already_exists"], false);
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();

    let (status, headers, body) = append(&state, &token, &id, 0, &content[..10]).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(headers.get(UPLOAD_OFFSET).unwrap(), "10");
    assert_eq!(body["offset"], 10);
    assert_eq!(body["upload_id"], id);

    // A second create for the same hash resumes the session at its offset.
    let resumed = start_upload(&state, &token, &hash).await;
    assert_eq!(resumed["upload_id"], id);
    assert_eq!(resumed["offset"], 10);
    assert_eq!(resumed["already_exists"], false);

    let (status, _, body) = append(&state, &token, &id, 10, &content[10..]).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["offset"], content.len());

    let (status, body) = complete(&state, &token, &id).await;
    assert_eq!(status, StatusCode::CREATED);
    assert_eq!(body["hash"], hash);
    assert_eq!(body["size"], content.len());
    assert_eq!(upload_count(&state), 0);

    let published = start_upload(&state, &token, &hash).await;
    assert_eq!(published["already_exists"], true);
    assert_eq!(published["upload_id"], Value::Null);
    assert_eq!(published["offset"], content.len());

    let (status, headers, body) = call(
        &state,
        Method::HEAD,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        headers.get(CONTENT_LENGTH).unwrap(),
        &content.len().to_string()
    );
    assert_eq!(headers.get(ETAG).unwrap(), &format!("\"{hash}\""));
    assert!(body.is_empty());

    let (status, headers, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        headers.get(CONTENT_LENGTH).unwrap(),
        &content.len().to_string()
    );
    assert_eq!(headers.get(ETAG).unwrap(), &format!("\"{hash}\""));
    assert_eq!(body.as_ref(), content);

    let blobs: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blobs")
        .fetch_one(state.db.pool())
        .await
        .expect("blobs");
    assert_eq!(blobs, 1);
    let uploads: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM uploads")
        .fetch_one(state.db.pool())
        .await
        .expect("uploads");
    assert_eq!(uploads, 0);
}

#[tokio::test]
async fn wrong_offset_returns_409_and_does_not_append() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"abcdefghij";
    let hash = sha256_hex(content);
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"].as_str().expect("upload id");

    let (status, headers, body) = append(&state, &token, id, 7, b"xx").await;
    assert_eq!(status, StatusCode::CONFLICT);
    assert_eq!(headers.get(UPLOAD_OFFSET).unwrap(), "0");
    assert_eq!(body["code"], "offset_mismatch");
    assert_eq!(body["details"]["offset"], 0);

    let (status, _, _) = append(&state, &token, id, 0, &content[..4]).await;
    assert_eq!(status, StatusCode::OK);
    let (status, headers, _) = append(&state, &token, id, 0, b"yy").await;
    assert_eq!(status, StatusCode::CONFLICT);
    assert_eq!(headers.get(UPLOAD_OFFSET).unwrap(), "4");

    let (status, _, _) = append(&state, &token, id, 4, &content[4..]).await;
    assert_eq!(status, StatusCode::OK);
    let (status, body) = complete(&state, &token, id).await;
    assert_eq!(status, StatusCode::CREATED, "{body}");

    let (status, _, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body.as_ref(), content);
}

#[tokio::test]
async fn complete_rejects_hash_mismatch_and_deletes_the_upload() {
    let (state, _dir, token) = fixture(&[]).await;
    let declared = sha256_hex(b"expected bytes");
    let actual = b"different bytes".to_vec();
    let session = start_upload(&state, &token, &declared).await;
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();

    let (status, _, _) = append(&state, &token, &id, 0, &actual).await;
    assert_eq!(status, StatusCode::OK);

    let (status, body) = complete(&state, &token, &id).await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(body["code"], "hash_mismatch");
    assert_eq!(body["details"]["expected"], declared);
    assert_eq!(body["details"]["actual"], sha256_hex(&actual));

    let (status, _, _) = call(
        &state,
        Method::HEAD,
        &format!("/api/v1/blobs/{declared}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::NOT_FOUND);
    assert_eq!(upload_count(&state), 0);
    let uploads: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM uploads")
        .fetch_one(state.db.pool())
        .await
        .expect("uploads");
    assert_eq!(uploads, 0);

    let restarted = start_upload(&state, &token, &declared).await;
    assert_eq!(restarted["already_exists"], false);
    assert_eq!(restarted["offset"], 0);
    assert_ne!(restarted["upload_id"], id);
}

#[tokio::test]
async fn range_downloads_honor_if_range() {
    let (state, _dir, token) = fixture(&[]).await;
    let content: Vec<u8> = (0..=255u8).cycle().take(1000).collect();
    let hash = publish(&state, &token, &content).await;
    let etag_value = format!("\"{hash}\"");

    let (status, headers, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![(RANGE, "bytes=0-15".to_string())],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(headers.get(CONTENT_RANGE).unwrap(), "bytes 0-15/1000");
    assert_eq!(headers.get(CONTENT_LENGTH).unwrap(), "16");
    assert_eq!(body.as_ref(), &content[..16]);

    let (status, headers, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![(RANGE, "bytes=990-".to_string())],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(headers.get(CONTENT_RANGE).unwrap(), "bytes 990-999/1000");
    assert_eq!(body.as_ref(), &content[990..]);

    let (status, headers, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![(RANGE, "bytes=-10".to_string())],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(headers.get(CONTENT_RANGE).unwrap(), "bytes 990-999/1000");
    assert_eq!(body.as_ref(), &content[990..]);

    let (status, headers, _) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![(RANGE, "bytes=1000-".to_string())],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::RANGE_NOT_SATISFIABLE);
    assert_eq!(headers.get(CONTENT_RANGE).unwrap(), "bytes */1000");

    let (status, _, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![
            (RANGE, "bytes=0-15".to_string()),
            (IF_RANGE, etag_value.clone()),
        ],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(body.as_ref(), &content[..16]);

    let (status, _, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![
            (RANGE, "bytes=0-15".to_string()),
            (IF_RANGE, "\"stale\"".to_string()),
        ],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body.as_ref(), content);

    let (status, _, body) = call(
        &state,
        Method::GET,
        &format!("/api/v1/blobs/{hash}"),
        &token,
        vec![(RANGE, "bytes=5-9".to_string()), (IF_RANGE, hash.clone())],
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(body.as_ref(), &content[5..10]);
}

#[tokio::test]
async fn cancel_upload_removes_the_session() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"cancel me";
    let hash = sha256_hex(content);
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();

    let (status, _, _) = append(&state, &token, &id, 0, &content[..4]).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(upload_count(&state), 1);

    let (status, _, _) = call(
        &state,
        Method::DELETE,
        &format!("/api/v1/uploads/{id}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::NO_CONTENT);
    assert_eq!(upload_count(&state), 0);

    let (status, _, _) = call(
        &state,
        Method::DELETE,
        &format!("/api/v1/uploads/{id}"),
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::NOT_FOUND);

    let (status, _) = complete(&state, &token, &id).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
}

#[tokio::test]
async fn quota_and_per_file_limits_return_413() {
    let (state, _dir, token) = fixture(&[("LETHE_QUOTA_BYTES", "4")]).await;
    let hash = sha256_hex(b"four");
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"].as_str().expect("upload id");

    let (status, _, _) = append(&state, &token, id, 0, b"four").await;
    assert_eq!(status, StatusCode::OK);
    let (status, _) = complete(&state, &token, id).await;
    assert_eq!(status, StatusCode::CREATED);

    let other = sha256_hex(b"x");
    let session = start_upload(&state, &token, &other).await;
    let other_id = session["upload_id"].as_str().expect("upload id");
    let (status, _, body) = append(&state, &token, other_id, 0, b"x").await;
    assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);
    assert_eq!(body["code"], "quota_exceeded");

    let (small_state, _small_dir, small_token) = fixture(&[("LETHE_MAX_FILE_BYTES", "4")]).await;
    let hash = sha256_hex(b"12345");
    let session = start_upload(&small_state, &small_token, &hash).await;
    let id = session["upload_id"].as_str().expect("upload id");
    let (status, _, body) = append(&small_state, &small_token, id, 0, b"12345").await;
    assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);
    assert_eq!(body["code"], "file_too_large");

    let offset: i64 = sqlx::query_scalar("SELECT offset FROM uploads WHERE id = ?")
        .bind(id)
        .fetch_one(small_state.db.pool())
        .await
        .expect("offset");
    assert_eq!(offset, 0);
}

#[tokio::test]
async fn invalid_hashes_ids_and_traversal_are_rejected() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"valid";
    let hash = sha256_hex(content);

    for uri in [
        "/api/v1/blobs/%2E%2E%2F%2E%2E%2Fetc%2Fpasswd".to_string(),
        format!("/api/v1/blobs/{}", "A".repeat(64)),
        "/api/v1/blobs/not-a-hash".to_string(),
    ] {
        let (status, _, body) =
            call(&state, Method::GET, &uri, &token, Vec::new(), Vec::new()).await;
        assert_eq!(status, StatusCode::BAD_REQUEST, "{uri}");
        assert_eq!(json_body(&body).await["code"], "invalid_hash");
    }

    let (status, _, _) = call(
        &state,
        Method::POST,
        "/api/v1/blobs/not-a-hash/uploads",
        &token,
        Vec::new(),
        Vec::new(),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);

    let (status, _, body) = call(
        &state,
        Method::PATCH,
        "/api/v1/uploads/not-a-uuid",
        &token,
        vec![(HeaderName::from_static(UPLOAD_OFFSET), "0".to_string())],
        b"x".to_vec(),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(json_body(&body).await["code"], "invalid_upload_id");

    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"].as_str().expect("upload id");
    let (status, _, body) = call(
        &state,
        Method::PATCH,
        &format!("/api/v1/uploads/{id}"),
        &token,
        Vec::new(),
        b"x".to_vec(),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(json_body(&body).await["code"], "missing_offset");
}

#[tokio::test]
async fn gc_removes_expired_upload_sessions_and_files() {
    let (state, _dir, token) = fixture(&[]).await;
    let hash = sha256_hex(b"expired");
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();
    let (status, _, _) = append(&state, &token, &id, 0, b"exp").await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(upload_count(&state), 1);

    sqlx::query("UPDATE uploads SET expires_at = '2000-01-01T00:00:00Z' WHERE id = ?")
        .bind(&id)
        .execute(state.db.pool())
        .await
        .expect("expire");

    let removed = purge_expired_uploads(&state.db, &state.blobs, &now_rfc3339())
        .await
        .expect("purge");
    assert_eq!(removed, 1);
    assert_eq!(upload_count(&state), 0);
    let uploads: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM uploads")
        .fetch_one(state.db.pool())
        .await
        .expect("uploads");
    assert_eq!(uploads, 0);

    let removed = purge_expired_uploads(&state.db, &state.blobs, &now_rfc3339())
        .await
        .expect("purge");
    assert_eq!(removed, 0);
}

#[tokio::test]
async fn complete_after_expiry_is_not_found_and_cleans_up() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"expired complete";
    let hash = sha256_hex(content);
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();
    let (status, _, _) = append(&state, &token, &id, 0, content).await;
    assert_eq!(status, StatusCode::OK);

    sqlx::query("UPDATE uploads SET expires_at = '2000-01-01T00:00:00Z' WHERE id = ?")
        .bind(&id)
        .execute(state.db.pool())
        .await
        .expect("expire");

    let (status, _) = complete(&state, &token, &id).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
    assert_eq!(upload_count(&state), 0);
    let uploads: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM uploads")
        .fetch_one(state.db.pool())
        .await
        .expect("uploads");
    assert_eq!(uploads, 0);
}

#[tokio::test]
async fn missing_upload_file_is_restarted_on_create_and_not_found_on_complete() {
    let (state, _dir, token) = fixture(&[]).await;
    let content = b"partial";
    let hash = sha256_hex(content);
    let session = start_upload(&state, &token, &hash).await;
    let id = session["upload_id"]
        .as_str()
        .expect("upload id")
        .to_string();
    let (status, _, _) = append(&state, &token, &id, 0, b"par").await;
    assert_eq!(status, StatusCode::OK);

    let id_uuid = uuid::Uuid::parse_str(&id).expect("uuid");
    std::fs::remove_file(state.blobs.upload_path(id_uuid)).expect("remove temp");

    let resumed = start_upload(&state, &token, &hash).await;
    assert_eq!(resumed["upload_id"], id);
    assert_eq!(resumed["offset"], 0);

    std::fs::remove_file(state.blobs.upload_path(id_uuid)).expect("remove temp");
    let (status, _) = complete(&state, &token, &id).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
    let uploads: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM uploads")
        .fetch_one(state.db.pool())
        .await
        .expect("uploads");
    assert_eq!(uploads, 0);
}
