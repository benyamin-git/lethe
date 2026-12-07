use std::collections::HashMap;
use std::fmt;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::{Mutex, MutexGuard};
use std::time::{Duration, Instant};

use axum::Json;
use axum::extract::{ConnectInfo, FromRequestParts};
use axum::http::header::{AUTHORIZATION, RETRY_AFTER, WWW_AUTHENTICATE};
use axum::http::request::Parts;
use axum::http::{HeaderValue, StatusCode};
use axum::response::{IntoResponse, Response};
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use rand::TryRng;
use rand::rngs::SysRng;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use subtle::ConstantTimeEq;
use uuid::Uuid;

use crate::db::{Db, DbError};
use crate::models::now_rfc3339;
use crate::state::AppState;

const FAILURE_THRESHOLD: u32 = 5;
const MAX_RETRY_SECONDS: u64 = 60;
const UNKNOWN_CLIENT: IpAddr = IpAddr::V4(Ipv4Addr::UNSPECIFIED);

/// A device approved to talk to this server. The plaintext token is never
/// stored; only its SHA-256 hex digest is kept.
#[derive(Debug, Clone)]
pub struct Device {
    pub id: Uuid,
    pub name: String,
    pub token_hash: String,
    pub created_at: String,
    pub last_seen_at: Option<String>,
    pub last_pull_revision: Option<i64>,
    pub revoked_at: Option<String>,
}

#[derive(Debug)]
pub enum TokenError {
    Db(DbError),
    Randomness(String),
}

impl fmt::Display for TokenError {
    fn fmt(&self, formatter: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Db(error) => write!(formatter, "{error}"),
            Self::Randomness(message) => {
                write!(formatter, "could not read system randomness: {message}")
            }
        }
    }
}

impl std::error::Error for TokenError {
    fn source(&self) -> Option<&(dyn std::error::Error + 'static)> {
        match self {
            Self::Db(error) => Some(error),
            Self::Randomness(_) => None,
        }
    }
}

impl From<DbError> for TokenError {
    fn from(error: DbError) -> Self {
        Self::Db(error)
    }
}

impl From<sqlx::Error> for TokenError {
    fn from(error: sqlx::Error) -> Self {
        Self::Db(error.into())
    }
}

/// Creates a device and returns its token exactly once. The token is 32 random
/// bytes encoded as unpadded base64url; only its hash is persisted.
pub async fn mint_token(db: &Db, name: &str) -> Result<(Device, String), TokenError> {
    let mut bytes = [0u8; 32];
    SysRng
        .try_fill_bytes(&mut bytes)
        .map_err(|error| TokenError::Randomness(error.to_string()))?;
    let token = URL_SAFE_NO_PAD.encode(bytes);

    let id = Uuid::new_v4();
    let created_at = now_rfc3339();
    let token_hash = hash_token(&token);

    sqlx::query("INSERT INTO devices (id, name, token_hash, created_at) VALUES (?, ?, ?, ?)")
        .bind(id.to_string())
        .bind(name)
        .bind(&token_hash)
        .bind(&created_at)
        .execute(db.pool())
        .await?;

    Ok((
        Device {
            id,
            name: name.to_string(),
            token_hash,
            created_at,
            last_seen_at: None,
            last_pull_revision: None,
            revoked_at: None,
        },
        token,
    ))
}

pub async fn list_devices(db: &Db) -> Result<Vec<Device>, DbError> {
    let rows = sqlx::query_as::<_, DeviceRow>(
        "SELECT id, name, token_hash, created_at, last_seen_at, last_pull_revision, revoked_at \
         FROM devices ORDER BY created_at, id",
    )
    .fetch_all(db.pool())
    .await?;

    rows.into_iter().map(Device::try_from).collect()
}

/// Revokes a device. Returns false when the device is unknown or already
/// revoked.
pub async fn revoke_device(db: &Db, id: Uuid) -> Result<bool, DbError> {
    let result =
        sqlx::query("UPDATE devices SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL")
            .bind(now_rfc3339())
            .bind(id.to_string())
            .execute(db.pool())
            .await?;
    Ok(result.rows_affected() > 0)
}

/// Returns the SHA-256 hex digest of a token, the only form stored on disk.
pub fn hash_token(token: &str) -> String {
    let digest = Sha256::digest(token.as_bytes());
    let mut hex = String::with_capacity(digest.len() * 2);
    for byte in digest {
        use std::fmt::Write;
        write!(&mut hex, "{byte:02x}").expect("writing to a String cannot fail");
    }
    hex
}

async fn authenticate(db: &Db, token: &str) -> Result<Option<Device>, DbError> {
    let hash = hash_token(token);
    let row = sqlx::query_as::<_, DeviceRow>(
        "SELECT id, name, token_hash, created_at, last_seen_at, last_pull_revision, revoked_at \
         FROM devices WHERE token_hash = ?",
    )
    .bind(&hash)
    .fetch_optional(db.pool())
    .await?;

    let Some(row) = row else {
        return Ok(None);
    };
    let mut device = Device::try_from(row)?;

    if !bool::from(device.token_hash.as_bytes().ct_eq(hash.as_bytes())) {
        return Ok(None);
    }
    if device.revoked_at.is_some() {
        return Ok(None);
    }

    let seen = now_rfc3339();
    sqlx::query("UPDATE devices SET last_seen_at = ? WHERE id = ?")
        .bind(&seen)
        .bind(device.id.to_string())
        .execute(db.pool())
        .await?;
    device.last_seen_at = Some(seen);

    Ok(Some(device))
}

#[derive(sqlx::FromRow)]
struct DeviceRow {
    id: String,
    name: String,
    token_hash: String,
    created_at: String,
    last_seen_at: Option<String>,
    last_pull_revision: Option<i64>,
    revoked_at: Option<String>,
}

impl TryFrom<DeviceRow> for Device {
    type Error = DbError;

    fn try_from(row: DeviceRow) -> Result<Self, DbError> {
        let id = Uuid::parse_str(&row.id).map_err(|_| DbError::InvalidUuid(row.id.clone()))?;
        Ok(Self {
            id,
            name: row.name,
            token_hash: row.token_hash,
            created_at: row.created_at,
            last_seen_at: row.last_seen_at,
            last_pull_revision: row.last_pull_revision,
            revoked_at: row.revoked_at,
        })
    }
}

/// In-memory per-IP authentication failure counter. After five failures the
/// address is blocked for one second; each further failure doubles the block up
/// to one minute. A successful authentication clears the address.
#[derive(Debug, Default)]
pub struct AuthLimiter {
    state: Mutex<HashMap<IpAddr, FailureState>>,
}

#[derive(Debug, Default)]
struct FailureState {
    failures: u32,
    blocked_until: Option<Instant>,
}

impl AuthLimiter {
    pub fn new() -> Self {
        Self::default()
    }

    /// Seconds until this address may try again, if it is currently blocked.
    pub fn retry_after(&self, ip: IpAddr) -> Option<u64> {
        let state = self.lock();
        let blocked_until = state.get(&ip)?.blocked_until?;
        let remaining = blocked_until.saturating_duration_since(Instant::now());
        if remaining.is_zero() {
            None
        } else {
            Some(remaining.as_millis().div_ceil(1000).max(1) as u64)
        }
    }

    /// Records a failed authentication. Returns the retry delay when this
    /// attempt should be answered with `429` instead of `401`.
    pub fn record_failure(&self, ip: IpAddr) -> Option<u64> {
        let mut state = self.lock();
        let entry = state.entry(ip).or_default();
        entry.failures = entry.failures.saturating_add(1);

        if entry.failures < FAILURE_THRESHOLD {
            return None;
        }

        let delay = retry_delay(entry.failures);
        entry.blocked_until = Some(Instant::now() + Duration::from_secs(delay));
        if entry.failures == FAILURE_THRESHOLD {
            None
        } else {
            Some(delay)
        }
    }

    pub fn record_success(&self, ip: IpAddr) {
        self.lock().remove(&ip);
    }

    fn lock(&self) -> MutexGuard<'_, HashMap<IpAddr, FailureState>> {
        self.state
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    }
}

fn retry_delay(failures: u32) -> u64 {
    let exponent = failures.saturating_sub(FAILURE_THRESHOLD).min(6);
    (1u64 << exponent).min(MAX_RETRY_SECONDS)
}

/// Extractor for routes that require a valid, non-revoked device token.
pub struct RequireDevice(pub Device);

impl FromRequestParts<AppState> for RequireDevice {
    type Rejection = AuthRejection;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let ip = client_ip(parts);

        if let Some(retry_after) = state.auth.retry_after(ip) {
            return Err(AuthRejection::rate_limited(retry_after));
        }

        let Some(token) = bearer_token(parts) else {
            return Err(failure_rejection(&state.auth, ip));
        };

        match authenticate(&state.db, token).await {
            Ok(Some(device)) => {
                state.auth.record_success(ip);
                Ok(RequireDevice(device))
            }
            Ok(None) => Err(failure_rejection(&state.auth, ip)),
            Err(error) => {
                tracing::error!(%error, "device authentication failed");
                Err(AuthRejection::internal())
            }
        }
    }
}

fn failure_rejection(limiter: &AuthLimiter, ip: IpAddr) -> AuthRejection {
    match limiter.record_failure(ip) {
        Some(retry_after) => AuthRejection::rate_limited(retry_after),
        None => AuthRejection::unauthorized(),
    }
}

fn bearer_token(parts: &Parts) -> Option<&str> {
    let value = parts.headers.get(AUTHORIZATION)?.to_str().ok()?;
    let mut pieces = value.split_whitespace();
    let scheme = pieces.next()?;
    let token = pieces.next()?;

    if !scheme.eq_ignore_ascii_case("bearer") || pieces.next().is_some() || token.is_empty() {
        return None;
    }
    Some(token)
}

fn client_ip(parts: &Parts) -> IpAddr {
    parts
        .extensions
        .get::<ConnectInfo<SocketAddr>>()
        .map(|info| info.0.ip())
        .unwrap_or(UNKNOWN_CLIENT)
}

/// Rejection carrying the standard error body plus the authentication headers.
#[derive(Debug)]
pub struct AuthRejection {
    status: StatusCode,
    code: &'static str,
    message: &'static str,
    retry_after: Option<u64>,
}

impl AuthRejection {
    fn unauthorized() -> Self {
        Self {
            status: StatusCode::UNAUTHORIZED,
            code: "unauthorized",
            message: "missing or invalid device token",
            retry_after: None,
        }
    }

    fn rate_limited(retry_after: u64) -> Self {
        Self {
            status: StatusCode::TOO_MANY_REQUESTS,
            code: "rate_limited",
            message: "too many authentication failures",
            retry_after: Some(retry_after),
        }
    }

    fn internal() -> Self {
        Self {
            status: StatusCode::INTERNAL_SERVER_ERROR,
            code: "internal",
            message: "could not verify the device token",
            retry_after: None,
        }
    }
}

impl IntoResponse for AuthRejection {
    fn into_response(self) -> Response {
        let details: Value = match self.retry_after {
            Some(seconds) => json!({ "retry_after": seconds }),
            None => json!({}),
        };
        let body = json!({
            "code": self.code,
            "message": self.message,
            "details": details,
        });
        let mut response = (self.status, Json(body)).into_response();

        if self.status == StatusCode::UNAUTHORIZED {
            response
                .headers_mut()
                .insert(WWW_AUTHENTICATE, HeaderValue::from_static("Bearer"));
        }
        if let Some(seconds) = self.retry_after
            && let Ok(value) = HeaderValue::from_str(&seconds.to_string())
        {
            response.headers_mut().insert(RETRY_AFTER, value);
        }

        response
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn retry_delay_doubles_and_caps_at_one_minute() {
        assert_eq!(retry_delay(5), 1);
        assert_eq!(retry_delay(6), 2);
        assert_eq!(retry_delay(7), 4);
        assert_eq!(retry_delay(8), 8);
        assert_eq!(retry_delay(9), 16);
        assert_eq!(retry_delay(10), 32);
        assert_eq!(retry_delay(11), 60);
        assert_eq!(retry_delay(30), 60);
    }

    #[test]
    fn limiter_blocks_after_five_failures_and_success_resets_it() {
        let limiter = AuthLimiter::new();
        let ip = IpAddr::V4(Ipv4Addr::LOCALHOST);

        for _ in 0..5 {
            assert_eq!(limiter.record_failure(ip), None);
        }
        assert_eq!(limiter.retry_after(ip), Some(1));

        limiter.record_success(ip);
        assert_eq!(limiter.retry_after(ip), None);
        assert_eq!(limiter.record_failure(ip), None);
    }
}
