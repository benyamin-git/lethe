use std::collections::HashSet;

use sqlx::{Sqlite, SqliteConnection, Transaction};
use time::OffsetDateTime;
use time::UtcOffset;
use time::format_description::well_known::Rfc3339;
use uuid::Uuid;

use crate::db::{Db, DbError};
use crate::models::sync::{
    Change, EntityType, MergePayload, Mutation, MutationResult, Op, PlayEventPayload,
    PlaylistItemPayload, PlaylistPayload, PullResponse, TrackPayload,
};
use crate::models::{now_rfc3339, rfc3339_after_days};

pub const DEFAULT_PULL_LIMIT: i64 = 500;
pub const MAX_PULL_LIMIT: i64 = 500;
pub const MAX_MUTATION_ID_LEN: usize = 128;

const PULL_SQL: &str = r#"
    SELECT entity_type, entity_id FROM (
        SELECT 'track' AS entity_type, id AS entity_id, revision
            FROM tracks WHERE revision > ?
        UNION ALL
        SELECT 'playlist', id, revision
            FROM playlists WHERE revision > ?
        UNION ALL
        SELECT 'play_event', id, revision
            FROM play_events WHERE revision > ?
    )
    ORDER BY revision, entity_type, entity_id
    LIMIT ?
"#;

const TRACK_SELECT: &str = r#"
    SELECT id, title, artist, album, album_artist, year, track_no, disc_no, genre,
           composer, comment, duration_ms, format, sample_rate, channels, bit_rate,
           relative_path, file_size, blob_hash, artwork_hash, favourite, youtube_id,
           revision, deleted_at
    FROM tracks WHERE id = ?
"#;

const PLAYLIST_SELECT: &str = r#"
    SELECT id, name, description, revision, deleted_at
    FROM playlists WHERE id = ?
"#;

const PLAY_EVENT_SELECT: &str = r#"
    SELECT id, track_id, device_id, played_at, offset_minutes, duration_ms, listened_ms,
           completed, skipped, title_snapshot, artist_snapshot, album_snapshot,
           genre_snapshot, artwork_hash_snapshot, revision
    FROM play_events WHERE id = ?
"#;

/// Returns one page of current records and tombstones after `cursor`.
pub async fn pull(db: &Db, cursor: i64, limit: i64) -> Result<PullResponse, DbError> {
    let limit = limit.clamp(1, MAX_PULL_LIMIT);
    let mut tx = db.pool().begin().await?;

    let rows = sqlx::query_as::<_, ChangeSummary>(PULL_SQL)
        .bind(cursor)
        .bind(cursor)
        .bind(cursor)
        .bind(limit + 1)
        .fetch_all(&mut *tx)
        .await?;

    let has_more = rows.len() as i64 > limit;
    let mut changes = Vec::new();

    for row in rows.into_iter().take(limit as usize) {
        let entity_type = EntityType::from_db(&row.entity_type).ok_or_else(|| {
            DbError::InvalidData(format!("unknown entity type {:?}", row.entity_type))
        })?;
        let change = load_change_on(&mut tx, entity_type, &row.entity_id)
            .await?
            .ok_or_else(|| {
                DbError::InvalidData(format!(
                    "{} {} is missing from its table",
                    row.entity_type, row.entity_id
                ))
            })?;
        changes.push(change);
    }

    let next_cursor = changes
        .last()
        .map(|change| change.revision)
        .unwrap_or(cursor);
    tx.commit().await?;

    Ok(PullResponse {
        changes,
        next_cursor,
        has_more,
    })
}

/// Records a successful pull on the authenticated device.
pub async fn record_pull(db: &Db, device_id: Uuid, revision: i64) -> Result<(), DbError> {
    sqlx::query(
        "UPDATE devices SET last_pull_revision = MAX(COALESCE(last_pull_revision, 0), ?) \
         WHERE id = ?",
    )
    .bind(revision)
    .bind(device_id.to_string())
    .execute(db.pool())
    .await?;
    Ok(())
}

/// Applies one mutation in its own transaction and turns every outcome into a
/// per-item result. The batch as a whole never fails because of one mutation.
pub async fn apply_mutation(db: &Db, trash_days: u64, mutation: &Mutation) -> MutationResult {
    let mutation_id = mutation.mutation_id.as_str();

    if mutation_id.is_empty() || mutation_id.len() > MAX_MUTATION_ID_LEN {
        return MutationResult::error(
            mutation_id,
            format!("mutation_id must be 1-{MAX_MUTATION_ID_LEN} characters"),
        );
    }

    match applied_revision(db, mutation_id).await {
        Ok(Some(revision)) => return MutationResult::applied(mutation_id, revision),
        Ok(None) => {}
        Err(error) => {
            tracing::error!(%error, "sync mutation lookup failed");
            return MutationResult::error(mutation_id, "could not apply mutation");
        }
    }

    if Uuid::parse_str(&mutation.entity_id).is_err() {
        return MutationResult::error(mutation_id, "entity_id must be a UUID");
    }

    let outcome = match mutation.entity_type {
        EntityType::Track => apply_track(db, trash_days, mutation).await,
        EntityType::Playlist => apply_playlist(db, mutation).await,
        EntityType::PlayEvent => apply_play_event(db, mutation).await,
    };

    match outcome {
        Ok(Outcome::Applied(revision)) => MutationResult::applied(mutation_id, revision),
        Ok(Outcome::Conflict) => {
            let current = match load_change(db, mutation.entity_type, &mutation.entity_id).await {
                Ok(current) => current,
                Err(error) => {
                    tracing::error!(%error, "sync conflict lookup failed");
                    None
                }
            };
            MutationResult::conflict(mutation_id, current)
        }
        Err(ApplyError::Invalid(message)) => MutationResult::error(mutation_id, message),
        Err(ApplyError::Db(error)) => {
            tracing::error!(%error, "sync mutation failed");
            MutationResult::error(mutation_id, "could not apply mutation")
        }
    }
}

async fn applied_revision(db: &Db, mutation_id: &str) -> Result<Option<i64>, DbError> {
    let revision: Option<i64> =
        sqlx::query_scalar("SELECT revision FROM revisions WHERE mutation_id = ?")
            .bind(mutation_id)
            .fetch_optional(db.pool())
            .await?;
    Ok(revision)
}

enum Outcome {
    Applied(i64),
    Conflict,
}

enum ApplyError {
    Invalid(String),
    Db(sqlx::Error),
}

impl From<sqlx::Error> for ApplyError {
    fn from(error: sqlx::Error) -> Self {
        Self::Db(error)
    }
}

fn invalid(message: impl Into<String>) -> ApplyError {
    ApplyError::Invalid(message.into())
}

async fn apply_track(db: &Db, trash_days: u64, mutation: &Mutation) -> Result<Outcome, ApplyError> {
    match mutation.op {
        Op::Upsert => {
            let payload = parse_track_payload(mutation)?;
            upsert_track(db, trash_days, mutation, payload).await
        }
        Op::Delete => delete_track(db, trash_days, mutation).await,
        Op::Restore => restore_track(db, mutation).await,
        Op::Merge => merge_track(db, trash_days, mutation).await,
    }
}

async fn upsert_track(
    db: &Db,
    trash_days: u64,
    mutation: &Mutation,
    payload: TrackPayload,
) -> Result<Outcome, ApplyError> {
    let mut tx = db.pool().begin().await?;
    let state = track_state(&mut tx, &mutation.entity_id).await?;
    let now = now_rfc3339();

    match state {
        None => {
            // A client that has never synced an entity sends base_revision 0;
            // anything else means it believes the server already has it.
            if mutation.base_revision.unwrap_or(0) != 0 {
                return Ok(Outcome::Conflict);
            }
            let revision = insert_revision(
                &mut tx,
                Some(&mutation.mutation_id),
                EntityType::Track,
                &mutation.entity_id,
                Op::Upsert,
                &now,
            )
            .await?;

            insert_track(&mut tx, &mutation.entity_id, &payload, &now, revision).await?;
            tx.commit().await?;
            Ok(Outcome::Applied(revision))
        }
        Some(state) => {
            if state.deleted_at.is_some() || mutation.base_revision != Some(state.revision) {
                return Ok(Outcome::Conflict);
            }

            let revision = insert_revision(
                &mut tx,
                Some(&mutation.mutation_id),
                EntityType::Track,
                &mutation.entity_id,
                Op::Upsert,
                &now,
            )
            .await?;

            sqlx::query(
                "UPDATE tracks SET title = ?, artist = ?, album = ?, album_artist = ?, \
                 year = ?, track_no = ?, disc_no = ?, genre = ?, composer = ?, comment = ?, \
                 duration_ms = ?, format = ?, sample_rate = ?, channels = ?, bit_rate = ?, \
                 relative_path = ?, file_size = ?, blob_hash = ?, artwork_hash = ?, \
                 favourite = ?, youtube_id = COALESCE(?, youtube_id), updated_at = ?, \
                 revision = ? WHERE id = ?",
            )
            .bind(&payload.title)
            .bind(&payload.artist)
            .bind(&payload.album)
            .bind(&payload.album_artist)
            .bind(payload.year)
            .bind(payload.track_no)
            .bind(payload.disc_no)
            .bind(&payload.genre)
            .bind(&payload.composer)
            .bind(&payload.comment)
            .bind(payload.duration_ms)
            .bind(&payload.format)
            .bind(payload.sample_rate)
            .bind(payload.channels)
            .bind(payload.bit_rate)
            .bind(&payload.relative_path)
            .bind(payload.file_size)
            .bind(&payload.blob_hash)
            .bind(&payload.artwork_hash)
            .bind(payload.favourite)
            .bind(payload.youtube_id.as_deref())
            .bind(&now)
            .bind(revision)
            .bind(&mutation.entity_id)
            .execute(&mut *tx)
            .await?;

            // A tag rewrite uploads new bytes and then updates the track. The
            // previous blob is now history: move it to the trash window unless
            // another live track still points at the same content.
            if let Some(previous_hash) = state.blob_hash.as_deref()
                && payload.blob_hash.as_deref() != Some(previous_hash)
            {
                trash_previous_blob(&mut tx, previous_hash, trash_days, &now).await?;
            }

            tx.commit().await?;
            Ok(Outcome::Applied(revision))
        }
    }
}

/// Marks a blob that a track no longer references as trash. Shared content is
/// left alone because one live reference keeps the blob usable.
async fn trash_previous_blob(
    tx: &mut Transaction<'_, Sqlite>,
    hash: &str,
    trash_days: u64,
    now: &str,
) -> Result<(), sqlx::Error> {
    let live_references: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM tracks WHERE blob_hash = ? AND deleted_at IS NULL",
    )
    .bind(hash)
    .fetch_one(&mut **tx)
    .await?;
    if live_references > 0 {
        return Ok(());
    }

    let purge_after = rfc3339_after_days(trash_days);
    sqlx::query(
        "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
         VALUES (?, 'tag_rewrite', ?, ?) \
         ON CONFLICT(hash) DO UPDATE SET reason = excluded.reason, \
         deleted_at = excluded.deleted_at, purge_after = excluded.purge_after",
    )
    .bind(hash)
    .bind(now)
    .bind(&purge_after)
    .execute(&mut **tx)
    .await?;

    sqlx::query("UPDATE blobs SET deleted_at = ? WHERE hash = ?")
        .bind(now)
        .bind(hash)
        .execute(&mut **tx)
        .await?;

    Ok(())
}

async fn delete_track(
    db: &Db,
    trash_days: u64,
    mutation: &Mutation,
) -> Result<Outcome, ApplyError> {
    let mut tx = db.pool().begin().await?;
    let Some(state) = track_state(&mut tx, &mutation.entity_id).await? else {
        return Ok(Outcome::Conflict);
    };
    if mutation.base_revision != Some(state.revision) {
        return Ok(Outcome::Conflict);
    }
    if state.deleted_at.is_some() {
        return Ok(Outcome::Applied(state.revision));
    }

    let now = now_rfc3339();
    let revision = insert_revision(
        &mut tx,
        Some(&mutation.mutation_id),
        EntityType::Track,
        &mutation.entity_id,
        Op::Delete,
        &now,
    )
    .await?;

    sqlx::query("UPDATE tracks SET deleted_at = ?, updated_at = ?, revision = ? WHERE id = ?")
        .bind(&now)
        .bind(&now)
        .bind(revision)
        .bind(&mutation.entity_id)
        .execute(&mut *tx)
        .await?;

    let playlist_ids: Vec<String> =
        sqlx::query_scalar("SELECT DISTINCT playlist_id FROM playlist_items WHERE track_id = ?")
            .bind(&mutation.entity_id)
            .fetch_all(&mut *tx)
            .await?;

    sqlx::query("DELETE FROM playlist_items WHERE track_id = ?")
        .bind(&mutation.entity_id)
        .execute(&mut *tx)
        .await?;

    for playlist_id in playlist_ids {
        let exists: Option<i64> = sqlx::query_scalar("SELECT revision FROM playlists WHERE id = ?")
            .bind(&playlist_id)
            .fetch_optional(&mut *tx)
            .await?;
        if exists.is_none() {
            continue;
        }

        let playlist_revision = insert_revision(
            &mut tx,
            None,
            EntityType::Playlist,
            &playlist_id,
            Op::Upsert,
            &now,
        )
        .await?;
        sqlx::query("UPDATE playlists SET updated_at = ?, revision = ? WHERE id = ?")
            .bind(&now)
            .bind(playlist_revision)
            .bind(&playlist_id)
            .execute(&mut *tx)
            .await?;
    }

    if let Some(blob_hash) = state.blob_hash.as_deref() {
        let live_references: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM tracks WHERE blob_hash = ? AND deleted_at IS NULL",
        )
        .bind(blob_hash)
        .fetch_one(&mut *tx)
        .await?;

        if live_references == 0 {
            let purge_after = rfc3339_after_days(trash_days);
            sqlx::query(
                "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
                 VALUES (?, 'track_deleted', ?, ?) \
                 ON CONFLICT(hash) DO UPDATE SET reason = excluded.reason, \
                 deleted_at = excluded.deleted_at, purge_after = excluded.purge_after",
            )
            .bind(blob_hash)
            .bind(&now)
            .bind(&purge_after)
            .execute(&mut *tx)
            .await?;

            sqlx::query("UPDATE blobs SET deleted_at = ? WHERE hash = ?")
                .bind(&now)
                .bind(blob_hash)
                .execute(&mut *tx)
                .await?;
        }
    }

    tx.commit().await?;
    Ok(Outcome::Applied(revision))
}

async fn restore_track(db: &Db, mutation: &Mutation) -> Result<Outcome, ApplyError> {
    let mut tx = db.pool().begin().await?;
    let Some(state) = track_state(&mut tx, &mutation.entity_id).await? else {
        return Ok(Outcome::Conflict);
    };
    if mutation.base_revision != Some(state.revision) {
        return Ok(Outcome::Conflict);
    }
    if state.deleted_at.is_none() {
        return Ok(Outcome::Applied(state.revision));
    }

    let now = now_rfc3339();
    let revision = insert_revision(
        &mut tx,
        Some(&mutation.mutation_id),
        EntityType::Track,
        &mutation.entity_id,
        Op::Restore,
        &now,
    )
    .await?;

    sqlx::query("UPDATE tracks SET deleted_at = NULL, updated_at = ?, revision = ? WHERE id = ?")
        .bind(&now)
        .bind(revision)
        .bind(&mutation.entity_id)
        .execute(&mut *tx)
        .await?;

    if let Some(blob_hash) = state.blob_hash.as_deref() {
        sqlx::query("DELETE FROM blob_trash WHERE hash = ?")
            .bind(blob_hash)
            .execute(&mut *tx)
            .await?;
        sqlx::query("UPDATE blobs SET deleted_at = NULL WHERE hash = ?")
            .bind(blob_hash)
            .execute(&mut *tx)
            .await?;
    }

    tx.commit().await?;
    Ok(Outcome::Applied(revision))
}

/// Folds the loser record into the survivor: applies the resolved survivor
/// fields and blob, moves playlist items and play history, soft-deletes the
/// loser and trashes any audio no live track references any more.
async fn merge_track(db: &Db, trash_days: u64, mutation: &Mutation) -> Result<Outcome, ApplyError> {
    let payload = parse_merge_payload(mutation)?;
    if payload.loser_id == mutation.entity_id {
        return Err(invalid("a track cannot be merged with itself"));
    }

    let mut tx = db.pool().begin().await?;
    let Some(survivor) = track_state(&mut tx, &mutation.entity_id).await? else {
        return Ok(Outcome::Conflict);
    };
    let Some(loser) = track_state(&mut tx, &payload.loser_id).await? else {
        return Ok(Outcome::Conflict);
    };
    if survivor.deleted_at.is_some() || loser.deleted_at.is_some() {
        return Ok(Outcome::Conflict);
    }
    if mutation.base_revision != Some(survivor.revision) || payload.loser_revision != loser.revision
    {
        return Ok(Outcome::Conflict);
    }

    let resolved_blob = payload.track.blob_hash.as_deref();
    let allowed = [survivor.blob_hash.as_deref(), loser.blob_hash.as_deref()];
    if !allowed.contains(&resolved_blob) {
        return Err(invalid(
            "merged blob_hash must come from one of the two tracks",
        ));
    }

    let now = now_rfc3339();
    let revision = insert_revision(
        &mut tx,
        Some(&mutation.mutation_id),
        EntityType::Track,
        &mutation.entity_id,
        Op::Merge,
        &now,
    )
    .await?;

    sqlx::query(
        "UPDATE tracks SET title = ?, artist = ?, album = ?, album_artist = ?, \
         year = ?, track_no = ?, disc_no = ?, genre = ?, composer = ?, comment = ?, \
         duration_ms = ?, format = ?, sample_rate = ?, channels = ?, bit_rate = ?, \
         relative_path = ?, file_size = ?, blob_hash = ?, artwork_hash = ?, \
         favourite = ?, youtube_id = COALESCE(?, youtube_id), updated_at = ?, \
         revision = ? WHERE id = ?",
    )
    .bind(&payload.track.title)
    .bind(&payload.track.artist)
    .bind(&payload.track.album)
    .bind(&payload.track.album_artist)
    .bind(payload.track.year)
    .bind(payload.track.track_no)
    .bind(payload.track.disc_no)
    .bind(&payload.track.genre)
    .bind(&payload.track.composer)
    .bind(&payload.track.comment)
    .bind(payload.track.duration_ms)
    .bind(&payload.track.format)
    .bind(payload.track.sample_rate)
    .bind(payload.track.channels)
    .bind(payload.track.bit_rate)
    .bind(&payload.track.relative_path)
    .bind(payload.track.file_size)
    .bind(&payload.track.blob_hash)
    .bind(&payload.track.artwork_hash)
    .bind(payload.track.favourite)
    .bind(payload.track.youtube_id.as_deref())
    .bind(&now)
    .bind(revision)
    .bind(&mutation.entity_id)
    .execute(&mut *tx)
    .await?;

    let loser_revision = insert_revision(
        &mut tx,
        None,
        EntityType::Track,
        &payload.loser_id,
        Op::Delete,
        &now,
    )
    .await?;
    sqlx::query("UPDATE tracks SET deleted_at = ?, updated_at = ?, revision = ? WHERE id = ?")
        .bind(&now)
        .bind(&now)
        .bind(loser_revision)
        .bind(&payload.loser_id)
        .execute(&mut *tx)
        .await?;

    let playlist_ids: Vec<String> =
        sqlx::query_scalar("SELECT DISTINCT playlist_id FROM playlist_items WHERE track_id = ?")
            .bind(&payload.loser_id)
            .fetch_all(&mut *tx)
            .await?;
    sqlx::query("UPDATE playlist_items SET track_id = ? WHERE track_id = ?")
        .bind(&mutation.entity_id)
        .bind(&payload.loser_id)
        .execute(&mut *tx)
        .await?;
    for playlist_id in playlist_ids {
        let exists: Option<i64> = sqlx::query_scalar("SELECT revision FROM playlists WHERE id = ?")
            .bind(&playlist_id)
            .fetch_optional(&mut *tx)
            .await?;
        if exists.is_none() {
            continue;
        }
        let playlist_revision = insert_revision(
            &mut tx,
            None,
            EntityType::Playlist,
            &playlist_id,
            Op::Upsert,
            &now,
        )
        .await?;
        sqlx::query("UPDATE playlists SET updated_at = ?, revision = ? WHERE id = ?")
            .bind(&now)
            .bind(playlist_revision)
            .bind(&playlist_id)
            .execute(&mut *tx)
            .await?;
    }

    sqlx::query("UPDATE play_events SET track_id = ? WHERE track_id = ?")
        .bind(&mutation.entity_id)
        .bind(&payload.loser_id)
        .execute(&mut *tx)
        .await?;

    let mut trashed = HashSet::new();
    for hash in [survivor.blob_hash.as_deref(), loser.blob_hash.as_deref()]
        .into_iter()
        .flatten()
    {
        if resolved_blob == Some(hash) || !trashed.insert(hash.to_string()) {
            continue;
        }
        let live_references: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM tracks WHERE blob_hash = ? AND deleted_at IS NULL",
        )
        .bind(hash)
        .fetch_one(&mut *tx)
        .await?;
        if live_references > 0 {
            continue;
        }
        let purge_after = rfc3339_after_days(trash_days);
        sqlx::query(
            "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
             VALUES (?, 'track_merged', ?, ?) \
             ON CONFLICT(hash) DO UPDATE SET reason = excluded.reason, \
             deleted_at = excluded.deleted_at, purge_after = excluded.purge_after",
        )
        .bind(hash)
        .bind(&now)
        .bind(&purge_after)
        .execute(&mut *tx)
        .await?;
        sqlx::query("UPDATE blobs SET deleted_at = ? WHERE hash = ?")
            .bind(&now)
            .bind(hash)
            .execute(&mut *tx)
            .await?;
    }

    tx.commit().await?;
    Ok(Outcome::Applied(revision))
}

async fn apply_playlist(db: &Db, mutation: &Mutation) -> Result<Outcome, ApplyError> {
    match mutation.op {
        Op::Upsert => {
            let payload = parse_playlist_payload(mutation)?;
            upsert_playlist(db, mutation, payload).await
        }
        Op::Delete => set_playlist_deleted(db, mutation, true).await,
        Op::Restore => set_playlist_deleted(db, mutation, false).await,
        Op::Merge => Err(invalid("merge is only supported for tracks")),
    }
}

async fn upsert_playlist(
    db: &Db,
    mutation: &Mutation,
    payload: PlaylistPayload,
) -> Result<Outcome, ApplyError> {
    let mut tx = db.pool().begin().await?;
    let state = playlist_state(&mut tx, &mutation.entity_id).await?;
    let now = now_rfc3339();

    match state {
        None => {
            // A client that has never synced an entity sends base_revision 0;
            // anything else means it believes the server already has it.
            if mutation.base_revision.unwrap_or(0) != 0 {
                return Ok(Outcome::Conflict);
            }
            let revision = insert_revision(
                &mut tx,
                Some(&mutation.mutation_id),
                EntityType::Playlist,
                &mutation.entity_id,
                Op::Upsert,
                &now,
            )
            .await?;

            sqlx::query(
                "INSERT INTO playlists (id, name, description, created_at, updated_at, revision) \
                 VALUES (?, ?, ?, ?, ?, ?)",
            )
            .bind(&mutation.entity_id)
            .bind(&payload.name)
            .bind(&payload.description)
            .bind(&now)
            .bind(&now)
            .bind(revision)
            .execute(&mut *tx)
            .await?;

            insert_playlist_items(&mut tx, &mutation.entity_id, &payload.items, &now).await?;
            tx.commit().await?;
            Ok(Outcome::Applied(revision))
        }
        Some(state) => {
            if state.deleted_at.is_some() || mutation.base_revision != Some(state.revision) {
                return Ok(Outcome::Conflict);
            }

            let revision = insert_revision(
                &mut tx,
                Some(&mutation.mutation_id),
                EntityType::Playlist,
                &mutation.entity_id,
                Op::Upsert,
                &now,
            )
            .await?;

            sqlx::query(
                "UPDATE playlists SET name = ?, description = ?, updated_at = ?, revision = ? \
                 WHERE id = ?",
            )
            .bind(&payload.name)
            .bind(&payload.description)
            .bind(&now)
            .bind(revision)
            .bind(&mutation.entity_id)
            .execute(&mut *tx)
            .await?;

            sqlx::query("DELETE FROM playlist_items WHERE playlist_id = ?")
                .bind(&mutation.entity_id)
                .execute(&mut *tx)
                .await?;
            insert_playlist_items(&mut tx, &mutation.entity_id, &payload.items, &now).await?;

            tx.commit().await?;
            Ok(Outcome::Applied(revision))
        }
    }
}

async fn set_playlist_deleted(
    db: &Db,
    mutation: &Mutation,
    deleted: bool,
) -> Result<Outcome, ApplyError> {
    let mut tx = db.pool().begin().await?;
    let Some(state) = playlist_state(&mut tx, &mutation.entity_id).await? else {
        return Ok(Outcome::Conflict);
    };
    if mutation.base_revision != Some(state.revision) {
        return Ok(Outcome::Conflict);
    }

    let already_in_state = state.deleted_at.is_some() == deleted;
    if already_in_state {
        return Ok(Outcome::Applied(state.revision));
    }

    let now = now_rfc3339();
    let op = if deleted { Op::Delete } else { Op::Restore };
    let revision = insert_revision(
        &mut tx,
        Some(&mutation.mutation_id),
        EntityType::Playlist,
        &mutation.entity_id,
        op,
        &now,
    )
    .await?;

    sqlx::query("UPDATE playlists SET deleted_at = ?, updated_at = ?, revision = ? WHERE id = ?")
        .bind(if deleted { Some(&now) } else { None })
        .bind(&now)
        .bind(revision)
        .bind(&mutation.entity_id)
        .execute(&mut *tx)
        .await?;

    tx.commit().await?;
    Ok(Outcome::Applied(revision))
}

async fn apply_play_event(db: &Db, mutation: &Mutation) -> Result<Outcome, ApplyError> {
    if mutation.op != Op::Upsert {
        return Err(invalid("play events are append-only"));
    }

    let payload = parse_play_event_payload(mutation)?;
    let existing: Option<i64> = sqlx::query_scalar("SELECT revision FROM play_events WHERE id = ?")
        .bind(&mutation.entity_id)
        .fetch_optional(db.pool())
        .await?;
    if let Some(revision) = existing {
        return Ok(Outcome::Applied(revision));
    }

    let mut tx = db.pool().begin().await?;
    let existing: Option<i64> = sqlx::query_scalar("SELECT revision FROM play_events WHERE id = ?")
        .bind(&mutation.entity_id)
        .fetch_optional(&mut *tx)
        .await?;
    if let Some(revision) = existing {
        return Ok(Outcome::Applied(revision));
    }

    let now = now_rfc3339();
    let revision = insert_revision(
        &mut tx,
        Some(&mutation.mutation_id),
        EntityType::PlayEvent,
        &mutation.entity_id,
        Op::Upsert,
        &now,
    )
    .await?;

    sqlx::query(
        "INSERT INTO play_events (id, track_id, device_id, played_at, offset_minutes, \
         duration_ms, listened_ms, completed, skipped, title_snapshot, artist_snapshot, \
         album_snapshot, genre_snapshot, artwork_hash_snapshot, created_at, revision) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(&mutation.entity_id)
    .bind(&payload.track_id)
    .bind(&payload.device_id)
    .bind(&payload.played_at)
    .bind(payload.offset_minutes)
    .bind(payload.duration_ms)
    .bind(payload.listened_ms)
    .bind(payload.completed)
    .bind(payload.skipped)
    .bind(&payload.title_snapshot)
    .bind(&payload.artist_snapshot)
    .bind(&payload.album_snapshot)
    .bind(&payload.genre_snapshot)
    .bind(&payload.artwork_hash_snapshot)
    .bind(&now)
    .bind(revision)
    .execute(&mut *tx)
    .await?;

    tx.commit().await?;
    Ok(Outcome::Applied(revision))
}

async fn insert_revision(
    tx: &mut Transaction<'_, Sqlite>,
    mutation_id: Option<&str>,
    entity_type: EntityType,
    entity_id: &str,
    op: Op,
    now: &str,
) -> Result<i64, sqlx::Error> {
    let result = sqlx::query(
        "INSERT INTO revisions (mutation_id, entity_type, entity_id, op, created_at) \
         VALUES (?, ?, ?, ?, ?)",
    )
    .bind(mutation_id)
    .bind(entity_type.as_str())
    .bind(entity_id)
    .bind(op.as_str())
    .bind(now)
    .execute(&mut **tx)
    .await?;
    Ok(result.last_insert_rowid())
}

async fn track_state(
    tx: &mut Transaction<'_, Sqlite>,
    entity_id: &str,
) -> Result<Option<TrackState>, sqlx::Error> {
    sqlx::query_as::<_, TrackState>(
        "SELECT revision, deleted_at, blob_hash FROM tracks WHERE id = ?",
    )
    .bind(entity_id)
    .fetch_optional(&mut **tx)
    .await
}

async fn playlist_state(
    tx: &mut Transaction<'_, Sqlite>,
    entity_id: &str,
) -> Result<Option<PlaylistState>, sqlx::Error> {
    sqlx::query_as::<_, PlaylistState>("SELECT revision, deleted_at FROM playlists WHERE id = ?")
        .bind(entity_id)
        .fetch_optional(&mut **tx)
        .await
}

async fn insert_track(
    tx: &mut Transaction<'_, Sqlite>,
    entity_id: &str,
    payload: &TrackPayload,
    now: &str,
    revision: i64,
) -> Result<(), sqlx::Error> {
    sqlx::query(
        "INSERT INTO tracks (id, title, artist, album, album_artist, year, track_no, disc_no, \
         genre, composer, comment, duration_ms, format, sample_rate, channels, bit_rate, \
         relative_path, file_size, blob_hash, artwork_hash, favourite, youtube_id, created_at, \
         updated_at, revision) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(entity_id)
    .bind(&payload.title)
    .bind(&payload.artist)
    .bind(&payload.album)
    .bind(&payload.album_artist)
    .bind(payload.year)
    .bind(payload.track_no)
    .bind(payload.disc_no)
    .bind(&payload.genre)
    .bind(&payload.composer)
    .bind(&payload.comment)
    .bind(payload.duration_ms)
    .bind(&payload.format)
    .bind(payload.sample_rate)
    .bind(payload.channels)
    .bind(payload.bit_rate)
    .bind(&payload.relative_path)
    .bind(payload.file_size)
    .bind(&payload.blob_hash)
    .bind(&payload.artwork_hash)
    .bind(payload.favourite)
    .bind(payload.youtube_id.as_deref())
    .bind(now)
    .bind(now)
    .bind(revision)
    .execute(&mut **tx)
    .await?;
    Ok(())
}

async fn insert_playlist_items(
    tx: &mut Transaction<'_, Sqlite>,
    playlist_id: &str,
    items: &[PlaylistItemPayload],
    now: &str,
) -> Result<(), sqlx::Error> {
    for item in items {
        sqlx::query(
            "INSERT INTO playlist_items (id, playlist_id, track_id, position, added_at) \
             VALUES (?, ?, ?, ?, ?)",
        )
        .bind(&item.id)
        .bind(playlist_id)
        .bind(&item.track_id)
        .bind(item.position)
        .bind(now)
        .execute(&mut **tx)
        .await?;
    }
    Ok(())
}

fn parse_track_payload(mutation: &Mutation) -> Result<TrackPayload, ApplyError> {
    let value = mutation
        .payload
        .clone()
        .ok_or_else(|| invalid("track payload is required"))?;
    let mut payload: TrackPayload = serde_json::from_value(value)
        .map_err(|_| invalid("track payload does not match the expected fields"))?;
    validate_track_payload(&mut payload)?;
    Ok(payload)
}

fn parse_merge_payload(mutation: &Mutation) -> Result<MergePayload, ApplyError> {
    let value = mutation
        .payload
        .clone()
        .ok_or_else(|| invalid("merge payload is required"))?;
    let mut payload: MergePayload = serde_json::from_value(value)
        .map_err(|_| invalid("merge payload does not match the expected fields"))?;
    Uuid::parse_str(&payload.loser_id).map_err(|_| invalid("loser_id must be a UUID"))?;
    if payload.loser_revision < 1 {
        return Err(invalid("loser_revision must be positive"));
    }
    validate_track_payload(&mut payload.track)?;
    Ok(payload)
}

fn validate_track_payload(payload: &mut TrackPayload) -> Result<(), ApplyError> {
    validate_hash("blob_hash", payload.blob_hash.as_deref())?;
    validate_hash("artwork_hash", payload.artwork_hash.as_deref())?;
    validate_youtube_id(&mut payload.youtube_id)?;
    if payload.duration_ms < 0 {
        return Err(invalid("duration_ms must not be negative"));
    }
    if payload.file_size < 0 {
        return Err(invalid("file_size must not be negative"));
    }
    Ok(())
}

fn validate_youtube_id(value: &mut Option<String>) -> Result<(), ApplyError> {
    let Some(raw) = value else {
        return Ok(());
    };
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.len() > 64
        || !trimmed
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || byte == b'_' || byte == b'-')
    {
        return Err(invalid(
            "youtube_id must be 1-64 ASCII letters, digits, '_' or '-'",
        ));
    }
    if trimmed.len() != raw.len() {
        *raw = trimmed.to_string();
    }
    Ok(())
}

fn parse_playlist_payload(mutation: &Mutation) -> Result<PlaylistPayload, ApplyError> {
    let value = mutation
        .payload
        .clone()
        .ok_or_else(|| invalid("playlist payload is required"))?;
    let payload: PlaylistPayload = serde_json::from_value(value)
        .map_err(|_| invalid("playlist payload does not match the expected fields"))?;

    let mut item_ids = HashSet::new();
    for item in &payload.items {
        Uuid::parse_str(&item.id).map_err(|_| invalid("playlist item id must be a UUID"))?;
        Uuid::parse_str(&item.track_id)
            .map_err(|_| invalid("playlist item track_id must be a UUID"))?;
        if !item.position.is_finite() {
            return Err(invalid("playlist item position must be finite"));
        }
        if !item_ids.insert(item.id.as_str()) {
            return Err(invalid("playlist item ids must be unique"));
        }
    }

    Ok(payload)
}

fn parse_play_event_payload(mutation: &Mutation) -> Result<PlayEventPayload, ApplyError> {
    let value = mutation
        .payload
        .clone()
        .ok_or_else(|| invalid("play event payload is required"))?;
    let mut payload: PlayEventPayload = serde_json::from_value(value)
        .map_err(|_| invalid("play event payload does not match the expected fields"))?;

    Uuid::parse_str(&payload.track_id)
        .map_err(|_| invalid("play event track_id must be a UUID"))?;
    validate_hash(
        "artwork_hash_snapshot",
        payload.artwork_hash_snapshot.as_deref(),
    )?;
    if payload.duration_ms < 0 || payload.listened_ms < 0 {
        return Err(invalid("play event durations must not be negative"));
    }

    let played_at = OffsetDateTime::parse(&payload.played_at, &Rfc3339)
        .map_err(|_| invalid("played_at must be an RFC 3339 timestamp"))?;
    payload.played_at = played_at
        .to_offset(UtcOffset::UTC)
        .format(&Rfc3339)
        .expect("RFC 3339 formatting is infallible for an OffsetDateTime");

    Ok(payload)
}

fn validate_hash(field: &str, value: Option<&str>) -> Result<(), ApplyError> {
    let Some(value) = value else {
        return Ok(());
    };
    if value.len() != 64
        || !value
            .bytes()
            .all(|byte| matches!(byte, b'0'..=b'9' | b'a'..=b'f'))
    {
        return Err(invalid(format!(
            "{field} must be 64 lowercase hex characters"
        )));
    }
    Ok(())
}

async fn load_change_on(
    conn: &mut SqliteConnection,
    entity_type: EntityType,
    entity_id: &str,
) -> Result<Option<Change>, sqlx::Error> {
    match entity_type {
        EntityType::Track => {
            let row = sqlx::query_as::<_, TrackRow>(TRACK_SELECT)
                .bind(entity_id)
                .fetch_optional(&mut *conn)
                .await?;
            Ok(row.map(TrackRow::into_change))
        }
        EntityType::Playlist => {
            let Some(row) = sqlx::query_as::<_, PlaylistRow>(PLAYLIST_SELECT)
                .bind(entity_id)
                .fetch_optional(&mut *conn)
                .await?
            else {
                return Ok(None);
            };

            let deleted = row.deleted_at.is_some();
            let payload = if deleted {
                None
            } else {
                let items = sqlx::query_as::<_, PlaylistItemRow>(
                    "SELECT id, track_id, position FROM playlist_items \
                     WHERE playlist_id = ? ORDER BY position, id",
                )
                .bind(entity_id)
                .fetch_all(&mut *conn)
                .await?;
                Some(PlaylistPayload {
                    name: row.name,
                    description: row.description,
                    items: items
                        .into_iter()
                        .map(|item| PlaylistItemPayload {
                            id: item.id,
                            track_id: item.track_id,
                            position: item.position,
                        })
                        .collect(),
                })
            };

            Ok(Some(Change::playlist(
                row.id,
                row.revision,
                deleted,
                payload,
            )))
        }
        EntityType::PlayEvent => {
            let row = sqlx::query_as::<_, PlayEventRow>(PLAY_EVENT_SELECT)
                .bind(entity_id)
                .fetch_optional(&mut *conn)
                .await?;
            Ok(row.map(PlayEventRow::into_change))
        }
    }
}

async fn load_change(
    db: &Db,
    entity_type: EntityType,
    entity_id: &str,
) -> Result<Option<Change>, DbError> {
    let mut conn = db.pool().acquire().await?;
    Ok(load_change_on(&mut conn, entity_type, entity_id).await?)
}

#[derive(sqlx::FromRow)]
struct ChangeSummary {
    entity_type: String,
    entity_id: String,
}

#[derive(sqlx::FromRow)]
struct TrackState {
    revision: i64,
    deleted_at: Option<String>,
    blob_hash: Option<String>,
}

#[derive(sqlx::FromRow)]
struct PlaylistState {
    revision: i64,
    deleted_at: Option<String>,
}

#[derive(sqlx::FromRow)]
struct TrackRow {
    id: String,
    title: String,
    artist: String,
    album: String,
    album_artist: String,
    year: Option<i64>,
    track_no: Option<i64>,
    disc_no: Option<i64>,
    genre: Option<String>,
    composer: Option<String>,
    comment: Option<String>,
    duration_ms: i64,
    format: String,
    sample_rate: Option<i64>,
    channels: Option<i64>,
    bit_rate: Option<i64>,
    relative_path: String,
    file_size: i64,
    blob_hash: Option<String>,
    artwork_hash: Option<String>,
    favourite: bool,
    youtube_id: Option<String>,
    revision: i64,
    deleted_at: Option<String>,
}

impl TrackRow {
    fn into_change(self) -> Change {
        let deleted = self.deleted_at.is_some();
        let payload = TrackPayload {
            title: self.title,
            artist: self.artist,
            album: self.album,
            album_artist: self.album_artist,
            year: self.year,
            track_no: self.track_no,
            disc_no: self.disc_no,
            genre: self.genre,
            composer: self.composer,
            comment: self.comment,
            duration_ms: self.duration_ms,
            format: self.format,
            sample_rate: self.sample_rate,
            channels: self.channels,
            bit_rate: self.bit_rate,
            relative_path: self.relative_path,
            file_size: self.file_size,
            blob_hash: self.blob_hash,
            artwork_hash: self.artwork_hash,
            favourite: self.favourite,
            youtube_id: self.youtube_id,
        };
        Change::track(
            self.id,
            self.revision,
            deleted,
            if deleted { None } else { Some(payload) },
        )
    }
}

#[derive(sqlx::FromRow)]
struct PlaylistRow {
    id: String,
    name: String,
    description: Option<String>,
    revision: i64,
    deleted_at: Option<String>,
}

#[derive(sqlx::FromRow)]
struct PlaylistItemRow {
    id: String,
    track_id: String,
    position: f64,
}

#[derive(sqlx::FromRow)]
struct PlayEventRow {
    id: String,
    track_id: String,
    device_id: String,
    played_at: String,
    offset_minutes: i32,
    duration_ms: i64,
    listened_ms: i64,
    completed: bool,
    skipped: bool,
    title_snapshot: String,
    artist_snapshot: String,
    album_snapshot: String,
    genre_snapshot: Option<String>,
    artwork_hash_snapshot: Option<String>,
    revision: i64,
}

impl PlayEventRow {
    fn into_change(self) -> Change {
        Change::play_event(
            self.id,
            self.revision,
            PlayEventPayload {
                track_id: self.track_id,
                device_id: self.device_id,
                played_at: self.played_at,
                offset_minutes: self.offset_minutes,
                duration_ms: self.duration_ms,
                listened_ms: self.listened_ms,
                completed: self.completed,
                skipped: self.skipped,
                title_snapshot: self.title_snapshot,
                artist_snapshot: self.artist_snapshot,
                album_snapshot: self.album_snapshot,
                genre_snapshot: self.genre_snapshot,
                artwork_hash_snapshot: self.artwork_hash_snapshot,
            },
        )
    }
}
