use std::net::{IpAddr, Ipv4Addr, SocketAddr};

use axum::body::Body;
use axum::extract::ConnectInfo;
use axum::http::header::{AUTHORIZATION, RETRY_AFTER, WWW_AUTHENTICATE};
use axum::http::{HeaderValue, Request, StatusCode};
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::{hash_token, list_devices, mint_token, revoke_device};
use lethe_server::config::Config;
use lethe_server::state::AppState;
use tempfile::TempDir;
use tower::ServiceExt;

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

fn status_request(token: Option<&str>, ip: IpAddr) -> Request<Body> {
    let mut request = Request::get("/api/v1/status").body(Body::empty()).unwrap();
    request
        .extensions_mut()
        .insert(ConnectInfo(SocketAddr::new(ip, 4242)));
    if let Some(token) = token {
        request.headers_mut().insert(
            AUTHORIZATION,
            HeaderValue::from_str(&format!("Bearer {token}")).expect("header"),
        );
    }
    request
}

async fn status_code(state: &AppState, token: Option<&str>, ip: IpAddr) -> StatusCode {
    app(state.clone())
        .oneshot(status_request(token, ip))
        .await
        .unwrap()
        .status()
}

#[tokio::test]
async fn missing_token_is_unauthorized() {
    let (state, _dir) = test_state().await;
    let response = app(state)
        .oneshot(status_request(None, IpAddr::V4(Ipv4Addr::LOCALHOST)))
        .await
        .unwrap();

    assert_eq!(response.status(), StatusCode::UNAUTHORIZED);
    assert_eq!(response.headers().get(WWW_AUTHENTICATE).unwrap(), "Bearer");

    let bytes = response.into_body().collect().await.unwrap().to_bytes();
    let body: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(body["code"], "unauthorized");
    assert_eq!(body["details"], serde_json::json!({}));
}

#[tokio::test]
async fn valid_token_reaches_status_and_updates_last_seen() {
    let (state, _dir) = test_state().await;
    let (device, token) = mint_token(&state.db, "Phone").await.expect("token");
    let ip = IpAddr::V4(Ipv4Addr::LOCALHOST);

    let before: Option<String> =
        sqlx::query_scalar("SELECT last_seen_at FROM devices WHERE id = ?")
            .bind(device.id.to_string())
            .fetch_one(state.db.pool())
            .await
            .unwrap();
    assert_eq!(before, None);

    assert_eq!(status_code(&state, Some(&token), ip).await, StatusCode::OK);

    let after: Option<String> = sqlx::query_scalar("SELECT last_seen_at FROM devices WHERE id = ?")
        .bind(device.id.to_string())
        .fetch_one(state.db.pool())
        .await
        .unwrap();
    assert!(after.is_some());
}

#[tokio::test]
async fn revoked_token_is_unauthorized() {
    let (state, _dir) = test_state().await;
    let (device, token) = mint_token(&state.db, "Phone").await.expect("token");
    assert!(revoke_device(&state.db, device.id).await.expect("revoke"));
    assert!(!revoke_device(&state.db, device.id).await.expect("revoke"));

    let code = status_code(&state, Some(&token), IpAddr::V4(Ipv4Addr::LOCALHOST)).await;
    assert_eq!(code, StatusCode::UNAUTHORIZED);
}

#[tokio::test]
async fn five_bad_tokens_then_rate_limited() {
    let (state, _dir) = test_state().await;
    let ip = IpAddr::V4(Ipv4Addr::new(192, 0, 2, 10));

    for _ in 0..5 {
        assert_eq!(
            status_code(&state, Some("not-a-real-token"), ip).await,
            StatusCode::UNAUTHORIZED
        );
    }

    let response = app(state)
        .oneshot(status_request(Some("not-a-real-token"), ip))
        .await
        .unwrap();
    assert_eq!(response.status(), StatusCode::TOO_MANY_REQUESTS);
    assert_eq!(response.headers().get(RETRY_AFTER).unwrap(), "1");
}

#[tokio::test]
async fn success_resets_the_failure_counter() {
    let (state, _dir) = test_state().await;
    let (_, token) = mint_token(&state.db, "Phone").await.expect("token");
    let ip = IpAddr::V4(Ipv4Addr::new(192, 0, 2, 11));

    for _ in 0..4 {
        assert_eq!(
            status_code(&state, Some("bad"), ip).await,
            StatusCode::UNAUTHORIZED
        );
    }
    assert_eq!(status_code(&state, Some(&token), ip).await, StatusCode::OK);

    for _ in 0..4 {
        assert_eq!(
            status_code(&state, Some("bad"), ip).await,
            StatusCode::UNAUTHORIZED
        );
    }
}

#[tokio::test]
async fn token_is_32_random_bytes_and_only_the_hash_is_stored() {
    let (state, _dir) = test_state().await;
    let (device, token) = mint_token(&state.db, "Phone").await.expect("token");

    let token_bytes =
        base64::Engine::decode(&base64::engine::general_purpose::URL_SAFE_NO_PAD, &token)
            .expect("base64url token");
    assert_eq!(token_bytes.len(), 32);

    let stored: String = sqlx::query_scalar("SELECT token_hash FROM devices WHERE id = ?")
        .bind(device.id.to_string())
        .fetch_one(state.db.pool())
        .await
        .unwrap();
    assert_eq!(stored, hash_token(&token));
    assert_eq!(stored.len(), 64);
    assert!(stored.chars().all(|c| c.is_ascii_hexdigit()));
    assert_ne!(stored, token);

    let devices = list_devices(&state.db).await.expect("devices");
    assert_eq!(devices.len(), 1);
    assert!(!format!("{devices:?}").contains(&token));
}
