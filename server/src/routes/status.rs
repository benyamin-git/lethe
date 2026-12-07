use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use sqlx::query_as;

use crate::auth::RequireDevice;
use crate::error::ApiError;
use crate::models::{StatusCounts, StatusResponse};
use crate::state::AppState;

/// Library totals, active devices and the current revision.
///
/// `storage_used_bytes` counts every blob row, including trashed blobs, because
/// the bytes stay on disk until GC. `devices` counts only non-revoked devices.
const STATUS_SQL: &str = r#"
    SELECT
        (SELECT COUNT(*) FROM tracks WHERE deleted_at IS NULL) AS tracks,
        (SELECT COUNT(*) FROM playlists WHERE deleted_at IS NULL) AS playlists,
        (SELECT COUNT(*) FROM play_events) AS play_events,
        (SELECT COUNT(*) FROM devices WHERE revoked_at IS NULL) AS devices,
        (SELECT COALESCE(SUM(size), 0) FROM blobs) AS storage_used_bytes,
        (SELECT COALESCE(MAX(revision), 0) FROM revisions) AS revision
"#;

pub async fn status(
    State(state): State<AppState>,
    _device: RequireDevice,
) -> Result<Json<StatusResponse>, ApiError> {
    let counts = query_as::<_, StatusCounts>(STATUS_SQL)
        .fetch_one(state.db.pool())
        .await
        .map_err(|error| {
            tracing::error!(%error, "status query failed");
            ApiError::new(
                StatusCode::INTERNAL_SERVER_ERROR,
                "internal",
                "could not read library status",
            )
        })?;

    Ok(Json(StatusResponse {
        tracks: counts.tracks,
        playlists: counts.playlists,
        play_events: counts.play_events,
        devices: counts.devices,
        storage_used_bytes: counts.storage_used_bytes,
        quota_bytes: state.config.quota_bytes,
        revision: counts.revision,
    }))
}
