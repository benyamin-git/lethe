pub mod health;
pub mod status;

use axum::Router;
use axum::routing::get;
use tower_http::trace::TraceLayer;

use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/health", get(health::health))
        .route("/version", get(health::version))
        .route("/api/v1/status", get(status::status))
        .fallback(health::fallback)
        .layer(TraceLayer::new_for_http())
}
