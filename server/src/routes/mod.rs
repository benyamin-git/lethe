pub mod health;
pub mod status;
pub mod sync;

use axum::Router;
use axum::extract::DefaultBodyLimit;
use axum::routing::{get, post};
use tower_http::trace::TraceLayer;

use crate::state::AppState;

/// The largest accepted push body. A full batch of track, playlist and play
/// event mutations stays well below this; anything larger is a client error.
const MAX_PUSH_BODY_BYTES: usize = 4 * 1024 * 1024;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/health", get(health::health))
        .route("/version", get(health::version))
        .route("/api/v1/status", get(status::status))
        .route("/api/v1/sync", get(sync::pull_changes))
        .route(
            "/api/v1/sync/push",
            post(sync::push).layer(DefaultBodyLimit::max(MAX_PUSH_BODY_BYTES)),
        )
        .fallback(health::fallback)
        .layer(TraceLayer::new_for_http())
}
