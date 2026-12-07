use axum::body::Body;
use axum::http::{Request, StatusCode};
use http_body_util::BodyExt;
use lethe_server::app;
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

async fn body_json(response: axum::response::Response) -> serde_json::Value {
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    serde_json::from_slice(&bytes).expect("json body")
}

#[tokio::test]
async fn health_reports_ok_and_version() {
    let (state, _dir) = test_state().await;
    let response = app(state)
        .oneshot(Request::get("/health").body(Body::empty()).unwrap())
        .await
        .unwrap();

    assert_eq!(response.status(), StatusCode::OK);
    let json = body_json(response).await;
    assert_eq!(json["status"], "ok");
    assert_eq!(json["version"], env!("CARGO_PKG_VERSION"));
}

#[tokio::test]
async fn version_reports_api_v1() {
    let (state, _dir) = test_state().await;
    let response = app(state)
        .oneshot(Request::get("/version").body(Body::empty()).unwrap())
        .await
        .unwrap();

    assert_eq!(response.status(), StatusCode::OK);
    let json = body_json(response).await;
    assert_eq!(json["version"], env!("CARGO_PKG_VERSION"));
    assert_eq!(json["api"], "v1");
}

#[tokio::test]
async fn unknown_route_uses_the_error_shape() {
    let (state, _dir) = test_state().await;
    let response = app(state)
        .oneshot(Request::get("/nope").body(Body::empty()).unwrap())
        .await
        .unwrap();

    assert_eq!(response.status(), StatusCode::NOT_FOUND);
    let json = body_json(response).await;
    assert_eq!(json["code"], "not_found");
    assert!(json["message"].as_str().is_some_and(|m| !m.is_empty()));
    assert!(json["details"].is_object());
}

#[test]
fn config_uses_documented_defaults() {
    let config = Config::from_vars(Vec::<(String, String)>::new()).unwrap();

    assert_eq!(config.bind.to_string(), "0.0.0.0:8080");
    assert_eq!(config.data_dir.to_string_lossy(), "/data");
    assert_eq!(config.log, "info");
    assert_eq!(config.max_file_bytes, 1_073_741_824);
    assert_eq!(config.quota_bytes, None);
    assert_eq!(config.trash_days, 30);
    assert_eq!(config.public_url, None);
}

#[test]
fn config_reads_overrides() {
    let vars = vec![
        ("LETHE_BIND".to_string(), "127.0.0.1:9000".to_string()),
        ("LETHE_DATA_DIR".to_string(), "/tmp/lethe".to_string()),
        ("LETHE_LOG".to_string(), "debug".to_string()),
        ("LETHE_MAX_FILE_BYTES".to_string(), "1024".to_string()),
        ("LETHE_QUOTA_BYTES".to_string(), "2048".to_string()),
        ("LETHE_TRASH_DAYS".to_string(), "7".to_string()),
        (
            "LETHE_PUBLIC_URL".to_string(),
            "https://music.example".to_string(),
        ),
    ];

    let config = Config::from_vars(vars).unwrap();

    assert_eq!(config.bind.to_string(), "127.0.0.1:9000");
    assert_eq!(config.data_dir.to_string_lossy(), "/tmp/lethe");
    assert_eq!(config.log, "debug");
    assert_eq!(config.max_file_bytes, 1024);
    assert_eq!(config.quota_bytes, Some(2048));
    assert_eq!(config.trash_days, 7);
    assert_eq!(config.public_url.as_deref(), Some("https://music.example"));
}

#[test]
fn config_rejects_an_invalid_bind_address() {
    let vars = vec![("LETHE_BIND".to_string(), "not-an-address".to_string())];

    let error = Config::from_vars(vars).unwrap_err();

    assert_eq!(error.var, "LETHE_BIND");
}
