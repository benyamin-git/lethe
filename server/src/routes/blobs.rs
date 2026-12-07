use std::io;

use axum::Json;
use axum::body::Body;
use axum::extract::{Path, State};
use axum::http::header::{
    ACCEPT_RANGES, CONTENT_LENGTH, CONTENT_RANGE, CONTENT_TYPE, ETAG, IF_RANGE, RANGE,
};
use axum::http::{HeaderMap, HeaderName, HeaderValue, StatusCode};
use axum::response::{IntoResponse, Response};
use bytes::Bytes;
use serde::Serialize;
use serde_json::json;
use sqlx::FromRow;
use tokio::io::AsyncReadExt;
use tokio_util::io::ReaderStream;
use uuid::Uuid;

use crate::auth::RequireDevice;
use crate::blobs::{append_chunk, hash_file, is_sha256};
use crate::error::ApiError;
use crate::gc::purge_expired_uploads;
use crate::models::{now_rfc3339, rfc3339_after_hours};
use crate::state::AppState;

pub const MAX_UPLOAD_CHUNK_BYTES: usize = 8 * 1024 * 1024;
const UPLOAD_TTL_HOURS: i64 = 24;
const BLOB_MEDIA_TYPE: &str = "application/octet-stream";
const UPLOAD_OFFSET: &str = "upload-offset";
const UPLOAD_OFFSET_STATIC: HeaderName = HeaderName::from_static("upload-offset");

#[derive(Debug, Serialize)]
pub struct UploadSession {
    upload_id: Option<String>,
    offset: u64,
    already_exists: bool,
}

#[derive(Debug, Serialize)]
pub struct UploadProgress {
    upload_id: String,
    offset: u64,
}

#[derive(Debug, Serialize)]
pub struct CompletedBlob {
    hash: String,
    size: u64,
}

#[derive(Debug, FromRow)]
struct UploadRow {
    id: String,
    hash: String,
    offset: i64,
    expires_at: String,
}

/// Starts or resumes an upload session for a content hash.
pub async fn create_upload(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(hash): Path<String>,
) -> Result<(StatusCode, Json<UploadSession>), ApiError> {
    validate_hash(&hash)?;

    if state.blobs.exists(&hash) {
        return Ok(existing_blob(&state, &hash).await);
    }

    let _guard = state.blobs.lock_writes().await;

    // Another request may have published it while this one waited.
    if state.blobs.exists(&hash) {
        return Ok(existing_blob(&state, &hash).await);
    }

    let now = now_rfc3339();
    purge_expired_uploads(&state.db, &state.blobs, &now)
        .await
        .map_err(storage_db_error)?;

    if let Some(row) = sqlx::query_as::<_, UploadRow>(
        "SELECT id, hash, offset, expires_at FROM uploads \
         WHERE hash = ? ORDER BY created_at DESC LIMIT 1",
    )
    .bind(&hash)
    .fetch_optional(state.db.pool())
    .await
    .map_err(db_error)?
    {
        let id = Uuid::parse_str(&row.id).map_err(|_| invalid_upload_id())?;
        let path = state.blobs.upload_path(id);
        let offset = u64::try_from(row.offset).unwrap_or(0);

        if path.is_file() {
            return Ok((
                StatusCode::CREATED,
                Json(UploadSession {
                    upload_id: Some(id.to_string()),
                    offset,
                    already_exists: false,
                }),
            ));
        }

        // The row survived but its partial file did not; restart this session.
        tokio::fs::write(&path, b"").await.map_err(storage_error)?;
        sqlx::query("UPDATE uploads SET offset = 0 WHERE id = ?")
            .bind(&row.id)
            .execute(state.db.pool())
            .await
            .map_err(db_error)?;
        return Ok((
            StatusCode::CREATED,
            Json(UploadSession {
                upload_id: Some(id.to_string()),
                offset: 0,
                already_exists: false,
            }),
        ));
    }

    ensure_quota(&state, 0).await?;

    let id = Uuid::new_v4();
    let path = state.blobs.upload_path(id);
    tokio::fs::write(&path, b"").await.map_err(storage_error)?;

    let expires_at = rfc3339_after_hours(UPLOAD_TTL_HOURS);
    if let Err(error) = sqlx::query(
        "INSERT INTO uploads (id, hash, offset, temp_path, created_at, expires_at) \
         VALUES (?, ?, 0, ?, ?, ?)",
    )
    .bind(id.to_string())
    .bind(&hash)
    .bind(path.to_string_lossy().as_ref())
    .bind(&now)
    .bind(&expires_at)
    .execute(state.db.pool())
    .await
    {
        let _ = tokio::fs::remove_file(&path).await;
        return Err(db_error(error));
    }

    Ok((
        StatusCode::CREATED,
        Json(UploadSession {
            upload_id: Some(id.to_string()),
            offset: 0,
            already_exists: false,
        }),
    ))
}

async fn existing_blob(state: &AppState, hash: &str) -> (StatusCode, Json<UploadSession>) {
    let size = state.blobs.size(hash).await.ok().flatten().unwrap_or(0);
    (
        StatusCode::CREATED,
        Json(UploadSession {
            upload_id: None,
            offset: size,
            already_exists: true,
        }),
    )
}

/// Appends one chunk at the offset supplied in `Upload-Offset`.
pub async fn append_upload(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(upload_id): Path<String>,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Response, ApiError> {
    let id = parse_upload_id(&upload_id)?;
    let requested = offset_header(&headers)?;
    let _guard = state.blobs.lock_writes().await;

    let Some(row) = load_upload(&state, id).await? else {
        return Err(upload_not_found());
    };
    if expired(&row) {
        cleanup_upload(&state, id).await?;
        return Err(upload_not_found());
    }

    let current = u64::try_from(row.offset).unwrap_or(0);
    if requested != current {
        return Err(offset_mismatch(current));
    }

    let new_offset = current
        .checked_add(body.len() as u64)
        .ok_or_else(|| file_too_large(&state))?;
    if new_offset > state.config.max_file_bytes {
        return Err(file_too_large(&state));
    }
    ensure_quota(&state, new_offset).await?;

    let path = state.blobs.upload_path(id);
    if !path.is_file() {
        cleanup_upload(&state, id).await?;
        return Err(upload_not_found());
    }

    append_chunk(&path, &body).await.map_err(storage_error)?;
    sqlx::query("UPDATE uploads SET offset = ? WHERE id = ?")
        .bind(i64::try_from(new_offset).unwrap_or(i64::MAX))
        .bind(id.to_string())
        .execute(state.db.pool())
        .await
        .map_err(db_error)?;

    let mut response = Json(UploadProgress {
        upload_id: id.to_string(),
        offset: new_offset,
    })
    .into_response();
    response.headers_mut().insert(
        UPLOAD_OFFSET_STATIC,
        HeaderValue::from_str(&new_offset.to_string()).expect("numeric header value"),
    );
    Ok(response)
}

/// Verifies the assembled file and publishes it under its hash.
pub async fn complete_upload(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(upload_id): Path<String>,
) -> Result<(StatusCode, Json<CompletedBlob>), ApiError> {
    let id = parse_upload_id(&upload_id)?;
    let _guard = state.blobs.lock_writes().await;

    let Some(row) = load_upload(&state, id).await? else {
        return Err(upload_not_found());
    };
    if expired(&row) {
        cleanup_upload(&state, id).await?;
        return Err(upload_not_found());
    }

    let path = state.blobs.upload_path(id);
    if !path.is_file() {
        cleanup_upload(&state, id).await?;
        return Err(upload_not_found());
    }

    let (actual_hash, size) = hash_file(&path).await.map_err(storage_error)?;
    let expected_offset = u64::try_from(row.offset).unwrap_or(0);
    if size != expected_offset {
        cleanup_upload(&state, id).await?;
        return Err(invalid_complete(
            "size_mismatch",
            "uploaded file size does not match the recorded offset",
            json!({ "expected_bytes": expected_offset, "actual_bytes": size }),
        ));
    }
    if actual_hash != row.hash {
        cleanup_upload(&state, id).await?;
        return Err(invalid_complete(
            "hash_mismatch",
            "uploaded bytes do not match the declared hash",
            json!({ "expected": row.hash, "actual": actual_hash }),
        ));
    }
    if size > state.config.max_file_bytes {
        cleanup_upload(&state, id).await?;
        return Err(file_too_large(&state));
    }
    ensure_quota(&state, size).await?;

    state
        .blobs
        .publish(&path, &row.hash)
        .await
        .map_err(storage_error)?;

    let now = now_rfc3339();
    let stored = async {
        let mut tx = state.db.pool().begin().await?;
        sqlx::query(
            "INSERT INTO blobs (hash, size, media_type, created_at, deleted_at) \
             VALUES (?, ?, ?, ?, NULL) \
             ON CONFLICT(hash) DO UPDATE SET size = excluded.size, \
             media_type = excluded.media_type, deleted_at = NULL",
        )
        .bind(&row.hash)
        .bind(i64::try_from(size).unwrap_or(i64::MAX))
        .bind(BLOB_MEDIA_TYPE)
        .bind(&now)
        .execute(&mut *tx)
        .await?;

        sqlx::query("DELETE FROM blob_trash WHERE hash = ?")
            .bind(&row.hash)
            .execute(&mut *tx)
            .await?;

        sqlx::query("DELETE FROM uploads WHERE id = ?")
            .bind(id.to_string())
            .execute(&mut *tx)
            .await?;

        tx.commit().await
    }
    .await;

    if let Err(error) = stored {
        let _ = state.blobs.delete(&row.hash).await;
        return Err(db_error(error));
    }

    Ok((
        StatusCode::CREATED,
        Json(CompletedBlob {
            hash: row.hash,
            size,
        }),
    ))
}

/// Cancels an upload session and removes its partial file.
pub async fn cancel_upload(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(upload_id): Path<String>,
) -> Result<StatusCode, ApiError> {
    let id = parse_upload_id(&upload_id)?;
    let _guard = state.blobs.lock_writes().await;

    if load_upload(&state, id).await?.is_none() {
        return Err(upload_not_found());
    }
    cleanup_upload(&state, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

/// Reports whether a blob exists and how many bytes it holds.
pub async fn head_blob(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(hash): Path<String>,
) -> Result<Response, ApiError> {
    validate_hash(&hash)?;

    let Some(size) = state.blobs.size(&hash).await.map_err(storage_error)? else {
        return Err(ApiError::not_found("blob not found"));
    };

    let mut response = StatusCode::OK.into_response();
    let headers = response.headers_mut();
    headers.insert(CONTENT_LENGTH, u64_header(size));
    headers.insert(ACCEPT_RANGES, HeaderValue::from_static("bytes"));
    headers.insert(ETAG, etag(&hash));
    Ok(response)
}

/// Downloads a blob, supporting a single `Range` and `If-Range`.
pub async fn get_blob(
    State(state): State<AppState>,
    _device: RequireDevice,
    Path(hash): Path<String>,
    headers: HeaderMap,
) -> Result<Response, ApiError> {
    validate_hash(&hash)?;

    let Some(size) = state.blobs.size(&hash).await.map_err(storage_error)? else {
        return Err(ApiError::not_found("blob not found"));
    };

    let tag = etag(&hash);
    let if_range_matches = headers
        .get(IF_RANGE)
        .and_then(|value| value.to_str().ok())
        .map(|value| value.trim().trim_matches('"') == hash)
        .unwrap_or(true);

    let range = if if_range_matches {
        headers.get(RANGE).and_then(|value| value.to_str().ok())
    } else {
        None
    };

    let Some(range) = range else {
        return full_response(&state, &hash, size, tag).await;
    };

    let (start, end) = match parse_range(range, size) {
        Ok(range) => range,
        Err(()) => {
            return Err(ApiError::new(
                StatusCode::RANGE_NOT_SATISFIABLE,
                "range_not_satisfiable",
                "requested range is not satisfiable",
            )
            .with_header(
                CONTENT_RANGE,
                HeaderValue::from_str(&format!("bytes */{size}")).expect("numeric header value"),
            ));
        }
    };

    let file = state
        .blobs
        .open_range(&hash, start)
        .await
        .map_err(storage_error)?;
    let length = end - start + 1;

    Response::builder()
        .status(StatusCode::PARTIAL_CONTENT)
        .header(CONTENT_TYPE, BLOB_MEDIA_TYPE)
        .header(CONTENT_LENGTH, u64_header(length))
        .header(CONTENT_RANGE, format!("bytes {start}-{end}/{size}"))
        .header(ACCEPT_RANGES, "bytes")
        .header(ETAG, tag)
        .body(Body::from_stream(ReaderStream::new(file.take(length))))
        .map_err(|error| {
            tracing::error!(%error, "could not build range response");
            internal_error()
        })
}

async fn full_response(
    state: &AppState,
    hash: &str,
    size: u64,
    tag: HeaderValue,
) -> Result<Response, ApiError> {
    let file = state
        .blobs
        .open_range(hash, 0)
        .await
        .map_err(storage_error)?;

    Response::builder()
        .status(StatusCode::OK)
        .header(CONTENT_TYPE, BLOB_MEDIA_TYPE)
        .header(CONTENT_LENGTH, u64_header(size))
        .header(ACCEPT_RANGES, "bytes")
        .header(ETAG, tag)
        .body(Body::from_stream(ReaderStream::new(file)))
        .map_err(|error| {
            tracing::error!(%error, "could not build blob response");
            internal_error()
        })
}

fn parse_range(value: &str, size: u64) -> Result<(u64, u64), ()> {
    let specification = value.strip_prefix("bytes=").ok_or(())?.trim();
    if specification.is_empty() || specification.contains(',') || size == 0 {
        return Err(());
    }

    let (start, end) = specification.split_once('-').ok_or(())?;
    let start = start.trim();
    let end = end.trim();

    if start.is_empty() {
        let suffix = end.parse::<u64>().map_err(|_| ())?;
        if suffix == 0 {
            return Err(());
        }
        let start = size.saturating_sub(suffix);
        return Ok((start, size - 1));
    }

    let start = start.parse::<u64>().map_err(|_| ())?;
    if start >= size {
        return Err(());
    }
    let end = if end.is_empty() {
        size - 1
    } else {
        end.parse::<u64>().map_err(|_| ())?.min(size - 1)
    };
    if end < start {
        return Err(());
    }
    Ok((start, end))
}

fn validate_hash(hash: &str) -> Result<(), ApiError> {
    if is_sha256(hash) {
        Ok(())
    } else {
        Err(ApiError::new(
            StatusCode::BAD_REQUEST,
            "invalid_hash",
            "blob hash must be 64 lowercase hex characters",
        ))
    }
}

fn parse_upload_id(value: &str) -> Result<Uuid, ApiError> {
    Uuid::parse_str(value).map_err(|_| invalid_upload_id())
}

fn invalid_upload_id() -> ApiError {
    ApiError::new(
        StatusCode::BAD_REQUEST,
        "invalid_upload_id",
        "upload id must be a UUID",
    )
}

fn offset_header(headers: &HeaderMap) -> Result<u64, ApiError> {
    headers
        .get(UPLOAD_OFFSET)
        .and_then(|value| value.to_str().ok())
        .ok_or_else(|| {
            ApiError::new(
                StatusCode::BAD_REQUEST,
                "missing_offset",
                "Upload-Offset header is required",
            )
        })?
        .parse()
        .map_err(|_| {
            ApiError::new(
                StatusCode::BAD_REQUEST,
                "invalid_offset",
                "Upload-Offset must be a non-negative integer",
            )
        })
}

async fn load_upload(state: &AppState, id: Uuid) -> Result<Option<UploadRow>, ApiError> {
    sqlx::query_as::<_, UploadRow>("SELECT id, hash, offset, expires_at FROM uploads WHERE id = ?")
        .bind(id.to_string())
        .fetch_optional(state.db.pool())
        .await
        .map_err(db_error)
}

fn expired(row: &UploadRow) -> bool {
    row.expires_at.as_str() <= now_rfc3339().as_str()
}

async fn cleanup_upload(state: &AppState, id: Uuid) -> Result<(), ApiError> {
    match tokio::fs::remove_file(state.blobs.upload_path(id)).await {
        Ok(()) => {}
        Err(error) if error.kind() == io::ErrorKind::NotFound => {}
        Err(error) => return Err(storage_error(error)),
    }
    sqlx::query("DELETE FROM uploads WHERE id = ?")
        .bind(id.to_string())
        .execute(state.db.pool())
        .await
        .map_err(db_error)?;
    Ok(())
}

async fn ensure_quota(state: &AppState, additional: u64) -> Result<(), ApiError> {
    let Some(quota) = state.config.quota_bytes else {
        return Ok(());
    };

    let used = storage_used(state).await?;
    if used.saturating_add(additional) > quota {
        let mut error = ApiError::new(
            StatusCode::PAYLOAD_TOO_LARGE,
            "quota_exceeded",
            "storage quota would be exceeded",
        );
        error.details = json!({
            "quota_bytes": quota,
            "used_bytes": used,
            "requested_bytes": additional,
        });
        return Err(error);
    }
    Ok(())
}

async fn storage_used(state: &AppState) -> Result<u64, ApiError> {
    let used: i64 = sqlx::query_scalar("SELECT COALESCE(SUM(size), 0) FROM blobs")
        .fetch_one(state.db.pool())
        .await
        .map_err(db_error)?;
    Ok(u64::try_from(used).unwrap_or(0))
}

fn offset_mismatch(current: u64) -> ApiError {
    let mut error = ApiError::new(
        StatusCode::CONFLICT,
        "offset_mismatch",
        "Upload-Offset does not match the stored offset",
    );
    error.details = json!({ "offset": current });
    error.with_header(
        UPLOAD_OFFSET_STATIC,
        HeaderValue::from_str(&current.to_string()).expect("numeric header value"),
    )
}

fn file_too_large(state: &AppState) -> ApiError {
    ApiError::new(
        StatusCode::PAYLOAD_TOO_LARGE,
        "file_too_large",
        format!(
            "blob exceeds the {} byte limit",
            state.config.max_file_bytes
        ),
    )
}

fn invalid_complete(
    code: &'static str,
    message: &'static str,
    details: serde_json::Value,
) -> ApiError {
    let mut error = ApiError::new(StatusCode::BAD_REQUEST, code, message);
    error.details = details;
    error
}

fn upload_not_found() -> ApiError {
    ApiError::not_found("upload session not found")
}

fn etag(hash: &str) -> HeaderValue {
    HeaderValue::from_str(&format!("\"{hash}\"")).expect("hash is a valid header value")
}

fn u64_header(value: u64) -> HeaderValue {
    HeaderValue::from_str(&value.to_string()).expect("numeric header value")
}

fn db_error(error: sqlx::Error) -> ApiError {
    tracing::error!(%error, "blob database operation failed");
    internal_error()
}

fn storage_db_error(error: crate::db::DbError) -> ApiError {
    tracing::error!(%error, "blob storage database operation failed");
    internal_error()
}

fn storage_error(error: io::Error) -> ApiError {
    tracing::error!(%error, "blob file operation failed");
    internal_error()
}

fn internal_error() -> ApiError {
    ApiError::new(
        StatusCode::INTERNAL_SERVER_ERROR,
        "internal",
        "could not access blob storage",
    )
}
