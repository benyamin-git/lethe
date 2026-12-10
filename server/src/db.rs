use std::fmt;
use std::fs;
use std::path::Path;
use std::time::Duration;

use sqlx::SqlitePool;
use sqlx::migrate::{MigrateError, Migrator};
use sqlx::sqlite::{SqliteConnectOptions, SqliteJournalMode, SqlitePoolOptions};

use crate::models::now_rfc3339;

/// Schema version this binary understands. A database at a higher version is
/// refused instead of being opened by an older binary.
pub const SCHEMA_VERSION: i64 = 2;

static MIGRATOR: Migrator = sqlx::migrate!("./migrations");

/// The server's SQLite database, kept in the configured data directory.
#[derive(Clone, Debug)]
pub struct Db {
    pool: SqlitePool,
}

#[derive(Debug)]
pub enum DbError {
    Io(std::io::Error),
    Sqlx(sqlx::Error),
    NewerSchema { found: i64, supported: i64 },
    MissingSchemaVersion,
    InvalidSchemaVersion(String),
    InvalidUuid(String),
    InvalidData(String),
    Storage(String),
    UnexpectedSchemaVersion { found: i64, expected: i64 },
}

impl fmt::Display for DbError {
    fn fmt(&self, formatter: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Io(error) => write!(formatter, "could not prepare data directory: {error}"),
            Self::Sqlx(error) => write!(formatter, "database error: {error}"),
            Self::NewerSchema { found, supported } => write!(
                formatter,
                "database schema version {found} is newer than this binary supports ({supported})"
            ),
            Self::MissingSchemaVersion => {
                write!(
                    formatter,
                    "database schema version is missing after migration"
                )
            }
            Self::InvalidSchemaVersion(value) => {
                write!(
                    formatter,
                    "database schema version {value:?} is not an integer"
                )
            }
            Self::InvalidUuid(value) => {
                write!(formatter, "database contains an invalid UUID {value:?}")
            }
            Self::InvalidData(value) => {
                write!(formatter, "database contains invalid data: {value}")
            }
            Self::Storage(message) => write!(formatter, "storage error: {message}"),
            Self::UnexpectedSchemaVersion { found, expected } => write!(
                formatter,
                "database schema version {found} does not match this binary ({expected})"
            ),
        }
    }
}

impl std::error::Error for DbError {
    fn source(&self) -> Option<&(dyn std::error::Error + 'static)> {
        match self {
            Self::Io(error) => Some(error),
            Self::Sqlx(error) => Some(error),
            _ => None,
        }
    }
}

impl From<std::io::Error> for DbError {
    fn from(error: std::io::Error) -> Self {
        Self::Io(error)
    }
}

impl From<sqlx::Error> for DbError {
    fn from(error: sqlx::Error) -> Self {
        Self::Sqlx(error)
    }
}

impl From<MigrateError> for DbError {
    fn from(error: MigrateError) -> Self {
        Self::Sqlx(error.into())
    }
}

impl Db {
    /// Opens the database in `data_dir`, creating the directory layout if needed.
    /// Call [`Db::migrate`] before serving requests.
    pub async fn connect(data_dir: &Path) -> Result<Self, DbError> {
        for child in ["", "blobs", "uploads", "backups"] {
            fs::create_dir_all(data_dir.join(child))?;
        }

        let options = SqliteConnectOptions::new()
            .filename(data_dir.join("lethe.db"))
            .create_if_missing(true)
            .journal_mode(SqliteJournalMode::Wal)
            .foreign_keys(true)
            .busy_timeout(Duration::from_secs(5));

        let pool = SqlitePoolOptions::new()
            .max_connections(5)
            .connect_with(options)
            .await?;

        Ok(Self { pool })
    }

    /// Opens an existing database without create or migration privileges.
    pub async fn connect_read_only(data_dir: &Path) -> Result<Self, DbError> {
        let options = SqliteConnectOptions::new()
            .filename(data_dir.join("lethe.db"))
            .read_only(true)
            .foreign_keys(true)
            .busy_timeout(Duration::from_secs(5));

        let pool = SqlitePoolOptions::new()
            .max_connections(1)
            .connect_with(options)
            .await?;

        Ok(Self { pool })
    }

    /// The schema version recorded in `meta`, if the database exists and has
    /// been migrated at least once.
    pub async fn schema_version(&self) -> Result<Option<i64>, DbError> {
        self.stored_schema_version().await
    }

    /// Applies embedded migrations and checks the resulting schema version.
    /// A database newer than this binary is refused before any migration runs.
    pub async fn migrate(&self) -> Result<(), DbError> {
        if let Some(found) = self.stored_schema_version().await? {
            self.check_schema(found)?;
        }

        MIGRATOR.run(&self.pool).await?;

        let found = self
            .stored_schema_version()
            .await?
            .ok_or(DbError::MissingSchemaVersion)?;
        if found != SCHEMA_VERSION {
            return Err(DbError::UnexpectedSchemaVersion {
                found,
                expected: SCHEMA_VERSION,
            });
        }

        self.ensure_server_identity().await?;
        Ok(())
    }

    pub fn pool(&self) -> &SqlitePool {
        &self.pool
    }

    fn check_schema(&self, found: i64) -> Result<(), DbError> {
        if found > SCHEMA_VERSION {
            return Err(DbError::NewerSchema {
                found,
                supported: SCHEMA_VERSION,
            });
        }
        Ok(())
    }

    async fn stored_schema_version(&self) -> Result<Option<i64>, DbError> {
        let has_meta: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'meta'",
        )
        .fetch_one(&self.pool)
        .await?;

        if has_meta == 0 {
            return Ok(None);
        }

        let value: Option<String> =
            sqlx::query_scalar("SELECT value FROM meta WHERE key = 'schema_version'")
                .fetch_optional(&self.pool)
                .await?;

        value
            .map(|value| {
                value
                    .parse::<i64>()
                    .map_err(|_| DbError::InvalidSchemaVersion(value))
            })
            .transpose()
    }

    async fn ensure_server_identity(&self) -> Result<(), DbError> {
        let exists: Option<String> =
            sqlx::query_scalar("SELECT value FROM meta WHERE key = 'server_id'")
                .fetch_optional(&self.pool)
                .await?;

        if exists.is_none() {
            sqlx::query("INSERT INTO meta (key, value) VALUES ('server_id', ?)")
                .bind(uuid::Uuid::new_v4().to_string())
                .execute(&self.pool)
                .await?;
        }

        let installed: Option<String> =
            sqlx::query_scalar("SELECT value FROM meta WHERE key = 'installed_at'")
                .fetch_optional(&self.pool)
                .await?;

        if installed.is_none() {
            sqlx::query("INSERT INTO meta (key, value) VALUES ('installed_at', ?)")
                .bind(now_rfc3339())
                .execute(&self.pool)
                .await?;
        }

        Ok(())
    }
}
