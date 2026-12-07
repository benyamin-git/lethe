use std::sync::Arc;

use crate::config::Config;
use crate::db::{Db, DbError};

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub db: Db,
}

impl AppState {
    /// Opens and migrates the database described by `config`.
    pub async fn new(config: Config) -> Result<Self, DbError> {
        let db = Db::connect(&config.data_dir).await?;
        db.migrate().await?;
        Ok(Self {
            config: Arc::new(config),
            db,
        })
    }
}
