use std::io;
use std::path::Path;

use serde::Serialize;
use time::OffsetDateTime;
use time::format_description::well_known::Rfc3339;
use tokio::fs;
use uuid::Uuid;

use crate::blobs::{BlobStore, blob_files};
use crate::db::{Db, DbError, SCHEMA_VERSION};

/// What one purge pass removed.
#[derive(Debug, Default, Serialize, PartialEq, Eq)]
pub struct PurgeCounts {
    pub uploads: u64,
    pub trash: u64,
    pub blobs: u64,
}

/// Purges expired upload sessions, expired blob trash that is no longer
/// referenced by a live track, and old unreferenced blob rows. `now` is
/// injected so tests can advance the clock.
pub async fn purge(
    db: &Db,
    store: &BlobStore,
    now: &str,
    trash_days: u64,
) -> Result<PurgeCounts, DbError> {
    let _guard = store.lock_writes().await;
    let uploads = purge_expired_uploads(db, store, now).await?;
    let trash = purge_expired_trash(db, store, now).await?;
    let cutoff = days_before(now, trash_days)?;
    let blobs = purge_unreferenced_blobs(db, store, &cutoff, now).await?;

    Ok(PurgeCounts {
        uploads,
        trash,
        blobs,
    })
}

/// Removes upload sessions whose deadline has passed, along with their
/// partial files.
pub async fn purge_expired_uploads(db: &Db, store: &BlobStore, now: &str) -> Result<u64, DbError> {
    let ids: Vec<String> = sqlx::query_scalar("SELECT id FROM uploads WHERE expires_at <= ?")
        .bind(now)
        .fetch_all(db.pool())
        .await?;

    let mut removed = 0;
    for id in ids {
        let upload_id = Uuid::parse_str(&id).map_err(|_| DbError::InvalidUuid(id.clone()))?;
        remove_file_if_present(&store.upload_path(upload_id)).await?;
        removed += sqlx::query("DELETE FROM uploads WHERE id = ?")
            .bind(&id)
            .execute(db.pool())
            .await?
            .rows_affected();
    }

    Ok(removed)
}

async fn purge_expired_trash(db: &Db, store: &BlobStore, now: &str) -> Result<u64, DbError> {
    let hashes: Vec<String> = sqlx::query_scalar(
        "SELECT t.hash FROM blob_trash t \
         WHERE t.purge_after <= ? \
           AND NOT EXISTS ( \
               SELECT 1 FROM tracks tr \
               WHERE tr.deleted_at IS NULL \
                 AND (tr.blob_hash = t.hash OR tr.artwork_hash = t.hash) \
           )",
    )
    .bind(now)
    .fetch_all(db.pool())
    .await?;

    let mut removed = 0;
    for hash in hashes {
        store
            .delete(&hash)
            .await
            .map_err(|error| DbError::Storage(format!("could not delete blob {hash}: {error}")))?;
        sqlx::query("DELETE FROM blobs WHERE hash = ?")
            .bind(&hash)
            .execute(db.pool())
            .await?;
        removed += sqlx::query("DELETE FROM blob_trash WHERE hash = ?")
            .bind(&hash)
            .execute(db.pool())
            .await?
            .rows_affected();
    }

    Ok(removed)
}

async fn purge_unreferenced_blobs(
    db: &Db,
    store: &BlobStore,
    cutoff: &str,
    now: &str,
) -> Result<u64, DbError> {
    let hashes: Vec<String> = sqlx::query_scalar(
        "SELECT b.hash FROM blobs b \
         WHERE b.created_at <= ? \
           AND NOT EXISTS ( \
               SELECT 1 FROM tracks tr \
               WHERE tr.deleted_at IS NULL \
                 AND (tr.blob_hash = b.hash OR tr.artwork_hash = b.hash) \
           ) \
           AND NOT EXISTS ( \
               SELECT 1 FROM blob_trash t \
               WHERE t.hash = b.hash AND t.purge_after > ? \
           )",
    )
    .bind(cutoff)
    .bind(now)
    .fetch_all(db.pool())
    .await?;

    let mut removed = 0;
    for hash in hashes {
        store
            .delete(&hash)
            .await
            .map_err(|error| DbError::Storage(format!("could not delete blob {hash}: {error}")))?;
        removed += sqlx::query("DELETE FROM blobs WHERE hash = ?")
            .bind(&hash)
            .execute(db.pool())
            .await?
            .rows_affected();
    }

    Ok(removed)
}

fn days_before(now: &str, days: u64) -> Result<String, DbError> {
    let parsed = OffsetDateTime::parse(now, &Rfc3339)
        .map_err(|error| DbError::Storage(format!("invalid purge clock {now:?}: {error}")))?;
    let days = i64::try_from(days).unwrap_or(i64::MAX).min(365_000);
    let when = parsed - time::Duration::days(days);
    Ok(when
        .replace_nanosecond(0)
        .unwrap_or(when)
        .format(&Rfc3339)
        .expect("RFC 3339 formatting is infallible for an OffsetDateTime"))
}

/// The result of a read-only health inspection.
#[derive(Debug, Clone, Serialize)]
pub struct DoctorReport {
    pub schema_version: Option<i64>,
    pub expected_schema_version: i64,
    pub referenced_blobs: u64,
    pub missing_blobs: Vec<String>,
    pub unreferenced_files: u64,
    pub free_bytes: u64,
    pub healthy: bool,
}

/// Opens the database read-only, checks the schema version, verifies that every
/// referenced blob file is present and counts unreferenced files.
pub async fn doctor(config: &crate::config::Config) -> Result<DoctorReport, DbError> {
    let db = Db::connect_read_only(&config.data_dir).await?;
    let schema_version = db.schema_version().await?;
    let mut healthy = schema_version == Some(SCHEMA_VERSION);

    let referenced: Vec<String> = sqlx::query_scalar(
        "SELECT DISTINCT hash FROM ( \
             SELECT blob_hash AS hash FROM tracks WHERE blob_hash IS NOT NULL \
             UNION \
             SELECT artwork_hash AS hash FROM tracks WHERE artwork_hash IS NOT NULL \
         )",
    )
    .fetch_all(db.pool())
    .await?;

    let store = BlobStore::from_data_dir(&config.data_dir);
    let mut missing_blobs = Vec::new();
    for hash in &referenced {
        if !store.exists(hash) {
            missing_blobs.push(hash.clone());
        }
    }
    if !missing_blobs.is_empty() {
        healthy = false;
    }

    let files = blob_files(store.root()).map_err(|error| {
        DbError::Storage(format!(
            "could not inspect {}: {error}",
            store.root().display()
        ))
    })?;
    let referenced_set: std::collections::HashSet<&str> =
        referenced.iter().map(String::as_str).collect();
    let unreferenced_files = files
        .iter()
        .filter(|path| {
            path.file_name()
                .and_then(|name| name.to_str())
                .map(|name| !referenced_set.contains(name))
                .unwrap_or(true)
        })
        .count() as u64;

    let free_bytes = fs2::available_space(&config.data_dir).unwrap_or(0);

    Ok(DoctorReport {
        schema_version,
        expected_schema_version: SCHEMA_VERSION,
        referenced_blobs: referenced.len() as u64,
        missing_blobs,
        unreferenced_files,
        free_bytes,
        healthy,
    })
}

async fn remove_file_if_present(path: &Path) -> Result<(), DbError> {
    match fs::remove_file(path).await {
        Ok(()) => Ok(()),
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(()),
        Err(error) => Err(DbError::Storage(format!(
            "could not remove {}: {error}",
            path.display()
        ))),
    }
}
