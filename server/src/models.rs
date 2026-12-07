use serde::Serialize;
use time::OffsetDateTime;
use time::format_description::well_known::Rfc3339;

pub mod sync;

/// The current instant as an RFC 3339 UTC string, the server's storage format.
pub fn now_rfc3339() -> String {
    OffsetDateTime::now_utc()
        .format(&Rfc3339)
        .expect("RFC 3339 formatting is infallible for an OffsetDateTime")
}

/// RFC 3339 UTC instant `days` from now, used for blob trash expiry.
pub fn rfc3339_after_days(days: u64) -> String {
    let days = i64::try_from(days).unwrap_or(i64::MAX).min(365_000);
    let when = OffsetDateTime::now_utc() + time::Duration::days(days);
    when.format(&Rfc3339)
        .expect("RFC 3339 formatting is infallible for an OffsetDateTime")
}

/// RFC 3339 UTC instant `hours` from now, used for upload session expiry.
pub fn rfc3339_after_hours(hours: i64) -> String {
    let when = OffsetDateTime::now_utc() + time::Duration::hours(hours);
    when.replace_nanosecond(0)
        .unwrap_or(when)
        .format(&Rfc3339)
        .expect("RFC 3339 formatting is infallible for an OffsetDateTime")
}

/// One-row aggregate backing [`StatusResponse`].
#[derive(Debug, sqlx::FromRow)]
pub struct StatusCounts {
    pub tracks: i64,
    pub playlists: i64,
    pub play_events: i64,
    pub devices: i64,
    pub storage_used_bytes: i64,
    pub revision: i64,
}

/// Response for `GET /api/v1/status`.
#[derive(Debug, Clone, Serialize)]
pub struct StatusResponse {
    pub tracks: i64,
    pub playlists: i64,
    pub play_events: i64,
    pub devices: i64,
    pub storage_used_bytes: i64,
    pub quota_bytes: Option<u64>,
    pub revision: i64,
}
