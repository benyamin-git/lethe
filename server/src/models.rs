use serde::Serialize;
use time::OffsetDateTime;
use time::format_description::well_known::Rfc3339;

/// The current instant as an RFC 3339 UTC string, the server's storage format.
pub fn now_rfc3339() -> String {
    OffsetDateTime::now_utc()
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
