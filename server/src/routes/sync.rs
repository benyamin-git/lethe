use axum::Json;
use axum::extract::{Query, State};
use axum::http::StatusCode;
use serde::Deserialize;

use crate::auth::RequireDevice;
use crate::error::ApiError;
use crate::models::sync::{PullResponse, PushRequest, PushResponse};
use crate::state::AppState;
use crate::sync::{DEFAULT_PULL_LIMIT, apply_mutation, pull, record_pull};

#[derive(Debug, Deserialize)]
pub struct PullQuery {
    #[serde(default)]
    cursor: i64,
    #[serde(default = "default_limit")]
    limit: i64,
}

fn default_limit() -> i64 {
    DEFAULT_PULL_LIMIT
}

/// Returns the next page of current records and tombstones after `cursor`.
pub async fn pull_changes(
    State(state): State<AppState>,
    device: RequireDevice,
    Query(query): Query<PullQuery>,
) -> Result<Json<PullResponse>, ApiError> {
    let page = pull(&state.db, query.cursor.max(0), query.limit)
        .await
        .map_err(|error| {
            tracing::error!(%error, "sync pull failed");
            ApiError::new(
                StatusCode::INTERNAL_SERVER_ERROR,
                "internal",
                "could not read sync changes",
            )
        })?;

    record_pull(&state.db, device.0.id, page.next_cursor)
        .await
        .map_err(|error| {
            tracing::error!(%error, "could not record pull revision");
            ApiError::new(
                StatusCode::INTERNAL_SERVER_ERROR,
                "internal",
                "could not record the pull revision",
            )
        })?;

    Ok(Json(page))
}

/// Applies a batch of mutations, reporting one outcome per mutation.
pub async fn push(
    State(state): State<AppState>,
    _device: RequireDevice,
    Json(request): Json<PushRequest>,
) -> Json<PushResponse> {
    let mut results = Vec::with_capacity(request.mutations.len());
    for mutation in &request.mutations {
        results.push(apply_mutation(&state.db, state.config.trash_days, mutation).await);
    }
    Json(PushResponse { results })
}
