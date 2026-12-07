use std::sync::Arc;

use crate::auth::AuthLimiter;
use crate::config::Config;
use crate::db::{Db, DbError};

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub db: Db,
    pub auth: Arc<AuthLimiter>,
}

impl AppState {
    /// Opens and migrates the database described by `config`.
    pub async fn new(config: Config) -> Result<Self, DbError> {
        let db = Db::connect(&config.data_dir).await?;
        db.migrate().await?;
        Ok(Self {
            config: Arc::new(config),
            db,
            auth: Arc::new(AuthLimiter::new()),
        })
    }
}
