use std::sync::Arc;

use crate::auth::AuthLimiter;
use crate::blobs::BlobStore;
use crate::config::Config;
use crate::db::{Db, DbError};

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub db: Db,
    pub auth: Arc<AuthLimiter>,
    pub blobs: Arc<BlobStore>,
}

impl AppState {
    /// Opens and migrates the database described by `config`.
    pub async fn new(config: Config) -> Result<Self, DbError> {
        let db = Db::connect(&config.data_dir).await?;
        db.migrate().await?;

        let blobs = BlobStore::from_data_dir(&config.data_dir);
        blobs.ensure_dirs().await.map_err(|error| {
            DbError::Storage(format!("could not create blob directories: {error}"))
        })?;

        Ok(Self {
            config: Arc::new(config),
            db,
            auth: Arc::new(AuthLimiter::new()),
            blobs: Arc::new(blobs),
        })
    }
}
