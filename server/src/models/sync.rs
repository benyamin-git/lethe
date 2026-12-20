use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum EntityType {
    Track,
    Playlist,
    PlayEvent,
}

impl EntityType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Track => "track",
            Self::Playlist => "playlist",
            Self::PlayEvent => "play_event",
        }
    }

    pub fn from_db(value: &str) -> Option<Self> {
        match value {
            "track" => Some(Self::Track),
            "playlist" => Some(Self::Playlist),
            "play_event" => Some(Self::PlayEvent),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Op {
    Upsert,
    Delete,
    Restore,
    Merge,
}

impl Op {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Upsert => "upsert",
            Self::Delete => "delete",
            Self::Restore => "restore",
            Self::Merge => "merge",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TrackPayload {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub album_artist: String,
    pub year: Option<i64>,
    pub track_no: Option<i64>,
    pub disc_no: Option<i64>,
    pub genre: Option<String>,
    pub composer: Option<String>,
    pub comment: Option<String>,
    pub duration_ms: i64,
    pub format: String,
    pub sample_rate: Option<i64>,
    pub channels: Option<i64>,
    pub bit_rate: Option<i64>,
    pub relative_path: String,
    pub file_size: i64,
    pub blob_hash: Option<String>,
    pub artwork_hash: Option<String>,
    #[serde(default)]
    pub favourite: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub youtube_id: Option<String>,
}

/// Resolved survivor fields plus the identity of the record being folded into
/// it. The survivor's revision travels in `base_revision`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MergePayload {
    pub loser_id: String,
    pub loser_revision: i64,
    pub track: TrackPayload,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlaylistPayload {
    pub name: String,
    pub description: Option<String>,
    pub items: Vec<PlaylistItemPayload>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlaylistItemPayload {
    pub id: String,
    pub track_id: String,
    pub position: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlayEventPayload {
    pub track_id: String,
    pub device_id: String,
    pub played_at: String,
    pub offset_minutes: i32,
    pub duration_ms: i64,
    pub listened_ms: i64,
    pub completed: bool,
    pub skipped: bool,
    pub title_snapshot: String,
    pub artist_snapshot: String,
    pub album_snapshot: String,
    pub genre_snapshot: Option<String>,
    pub artwork_hash_snapshot: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Mutation {
    pub mutation_id: String,
    pub entity_type: EntityType,
    pub entity_id: String,
    pub op: Op,
    #[serde(default)]
    pub base_revision: Option<i64>,
    #[serde(default)]
    pub payload: Option<Value>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PushRequest {
    pub mutations: Vec<Mutation>,
}

#[derive(Debug, Clone, Serialize)]
pub struct PushResponse {
    pub results: Vec<MutationResult>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum MutationStatus {
    Applied,
    Conflict,
    Error,
}

#[derive(Debug, Clone, Serialize)]
pub struct MutationResult {
    pub mutation_id: String,
    pub status: MutationStatus,
    pub revision: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub current: Option<Change>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<String>,
}

impl MutationResult {
    pub fn applied(mutation_id: &str, revision: i64) -> Self {
        Self {
            mutation_id: mutation_id.to_string(),
            status: MutationStatus::Applied,
            revision: Some(revision),
            current: None,
            error: None,
        }
    }

    pub fn conflict(mutation_id: &str, current: Option<Change>) -> Self {
        Self {
            mutation_id: mutation_id.to_string(),
            status: MutationStatus::Conflict,
            revision: current.as_ref().map(|change| change.revision),
            current,
            error: None,
        }
    }

    pub fn error(mutation_id: &str, message: impl Into<String>) -> Self {
        Self {
            mutation_id: mutation_id.to_string(),
            status: MutationStatus::Error,
            revision: None,
            current: None,
            error: Some(message.into()),
        }
    }
}

/// One current record or tombstone in a pull page.
#[derive(Debug, Clone, Serialize)]
pub struct Change {
    pub entity_type: EntityType,
    pub entity_id: String,
    pub revision: i64,
    pub deleted: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub track: Option<TrackPayload>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub playlist: Option<PlaylistPayload>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub play_event: Option<PlayEventPayload>,
}

impl Change {
    pub fn track(
        entity_id: String,
        revision: i64,
        deleted: bool,
        payload: Option<TrackPayload>,
    ) -> Self {
        Self {
            entity_type: EntityType::Track,
            entity_id,
            revision,
            deleted,
            track: payload,
            playlist: None,
            play_event: None,
        }
    }

    pub fn playlist(
        entity_id: String,
        revision: i64,
        deleted: bool,
        payload: Option<PlaylistPayload>,
    ) -> Self {
        Self {
            entity_type: EntityType::Playlist,
            entity_id,
            revision,
            deleted,
            track: None,
            playlist: payload,
            play_event: None,
        }
    }

    pub fn play_event(entity_id: String, revision: i64, payload: PlayEventPayload) -> Self {
        Self {
            entity_type: EntityType::PlayEvent,
            entity_id,
            revision,
            deleted: false,
            track: None,
            playlist: None,
            play_event: Some(payload),
        }
    }
}

#[derive(Debug, Clone, Serialize)]
pub struct PullResponse {
    pub changes: Vec<Change>,
    pub next_cursor: i64,
    pub has_more: bool,
}
