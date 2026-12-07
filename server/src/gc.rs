use std::io;
use std::path::Path;

use tokio::fs;
use uuid::Uuid;

use crate::blobs::BlobStore;
use crate::db::{Db, DbError};

/// Removes upload sessions whose deadline has passed, along with their
/// partial files. `now` is injected so tests can advance the clock.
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
