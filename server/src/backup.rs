use std::ffi::OsStr;
use std::fmt;
use std::fs::{self, File};
use std::io;
use std::path::{Component, Path, PathBuf};

use flate2::Compression;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use serde::{Deserialize, Serialize};
use tar::{Archive, Builder, EntryType, Header};
use uuid::Uuid;

use crate::blobs::{BlobStore, blob_files, is_sha256};
use crate::config::Config;
use crate::db::{Db, DbError, SCHEMA_VERSION};
use crate::models::now_rfc3339;

pub const BACKUP_FORMAT_VERSION: u32 = 1;
const MANIFEST_FILE: &str = "manifest.json";
const DATABASE_FILE: &str = "lethe.db";
const BLOB_DIR: &str = "blobs";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Manifest {
    pub format_version: u32,
    pub server_version: String,
    pub schema_version: i64,
    pub created_at: String,
    pub blob_count: u64,
}

#[derive(Debug, Clone, Serialize)]
pub struct BackupSummary {
    pub path: PathBuf,
    pub schema_version: i64,
    pub blob_count: u64,
}

#[derive(Debug, Clone, Serialize)]
pub struct RestoreSummary {
    pub schema_version: i64,
    pub blob_count: u64,
}

#[derive(Debug)]
pub enum BackupError {
    Db(DbError),
    Io(io::Error),
    Archive(String),
    InvalidArchive(String),
    TargetNotEmpty(PathBuf),
}

impl fmt::Display for BackupError {
    fn fmt(&self, formatter: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Db(error) => write!(formatter, "{error}"),
            Self::Io(error) => write!(formatter, "{error}"),
            Self::Archive(message) => write!(formatter, "backup archive error: {message}"),
            Self::InvalidArchive(message) => {
                write!(formatter, "invalid backup archive: {message}")
            }
            Self::TargetNotEmpty(path) => write!(
                formatter,
                "{} is not empty; pass --force to replace its database and blobs",
                path.display()
            ),
        }
    }
}

impl std::error::Error for BackupError {
    fn source(&self) -> Option<&(dyn std::error::Error + 'static)> {
        match self {
            Self::Db(error) => Some(error),
            Self::Io(error) => Some(error),
            _ => None,
        }
    }
}

impl From<DbError> for BackupError {
    fn from(error: DbError) -> Self {
        Self::Db(error)
    }
}

impl From<io::Error> for BackupError {
    fn from(error: io::Error) -> Self {
        Self::Io(error)
    }
}

impl From<sqlx::Error> for BackupError {
    fn from(error: sqlx::Error) -> Self {
        Self::Db(DbError::Sqlx(error))
    }
}

/// Creates a gzipped tar archive containing a consistent SQLite snapshot, a
/// manifest and every published blob file.
pub async fn backup(config: &Config, out: &Path) -> Result<BackupSummary, BackupError> {
    let db = Db::connect(&config.data_dir).await?;
    db.migrate().await?;
    let schema_version = db
        .schema_version()
        .await?
        .ok_or(DbError::MissingSchemaVersion)?;

    let store = BlobStore::from_data_dir(&config.data_dir);
    store.ensure_dirs().await?;

    let backup_dir = config.data_dir.join("backups");
    fs::create_dir_all(&backup_dir)?;
    let staging = tempfile::Builder::new()
        .prefix(".backup-")
        .tempdir_in(&backup_dir)?;
    let snapshot = staging.path().join(DATABASE_FILE);
    let escaped_snapshot = snapshot.to_string_lossy().replace('\'', "''");
    sqlx::query(sqlx::AssertSqlSafe(format!(
        "VACUUM INTO '{escaped_snapshot}'"
    )))
    .execute(db.pool())
    .await?;
    if !snapshot.is_file() {
        return Err(BackupError::Archive(
            "SQLite did not create the snapshot file".to_string(),
        ));
    }

    // Uploads and GC take this lock, so the blob tree cannot change while it
    // is being archived.
    let _guard = store.lock_writes().await;
    let files = blob_files(store.root())?;
    let blob_count = files.len() as u64;

    let manifest = Manifest {
        format_version: BACKUP_FORMAT_VERSION,
        server_version: env!("CARGO_PKG_VERSION").to_string(),
        schema_version,
        created_at: now_rfc3339(),
        blob_count,
    };
    let manifest_json = serde_json::to_vec_pretty(&manifest)
        .map_err(|error| BackupError::Archive(format!("could not encode the manifest: {error}")))?;

    if let Some(parent) = out.parent()
        && !parent.as_os_str().is_empty()
    {
        fs::create_dir_all(parent)?;
    }

    let mut temp_name = out.as_os_str().to_os_string();
    temp_name.push(format!(".tmp-{}", Uuid::new_v4()));
    let temp_out = PathBuf::from(temp_name);

    let written = write_archive(&temp_out, &snapshot, store.root(), &files, &manifest_json);
    if let Err(error) = written {
        let _ = fs::remove_file(&temp_out);
        return Err(error);
    }

    fs::rename(&temp_out, out)?;

    Ok(BackupSummary {
        path: out.to_path_buf(),
        schema_version,
        blob_count,
    })
}

fn write_archive(
    out: &Path,
    snapshot: &Path,
    blob_root: &Path,
    files: &[PathBuf],
    manifest: &[u8],
) -> Result<(), BackupError> {
    let file = File::create(out)?;
    let encoder = GzEncoder::new(file, Compression::default());
    let mut builder = Builder::new(encoder);

    let mut header = Header::new_gnu();
    header.set_mode(0o644);
    header.set_mtime(0);
    header.set_size(manifest.len() as u64);
    header.set_cksum();
    builder.append_data(&mut header, MANIFEST_FILE, manifest)?;
    builder.append_path_with_name(snapshot, DATABASE_FILE)?;

    for path in files {
        let relative = path.strip_prefix(blob_root).map_err(|_| {
            BackupError::Archive(format!("{} is outside the blob root", path.display()))
        })?;
        builder.append_path_with_name(path, Path::new(BLOB_DIR).join(relative))?;
    }

    let encoder = builder.into_inner()?;
    let file = encoder.finish()?;
    file.sync_all()?;
    Ok(())
}

/// Restores a backup archive into an empty data directory, or replaces the
/// database and blobs when `force` is set.
pub async fn restore(
    config: &Config,
    from: &Path,
    force: bool,
) -> Result<RestoreSummary, BackupError> {
    restore_to(&config.data_dir, from, force).await
}

pub async fn restore_to(
    data_dir: &Path,
    from: &Path,
    force: bool,
) -> Result<RestoreSummary, BackupError> {
    let created_target = !data_dir.exists();
    fs::create_dir_all(data_dir)?;
    let result = restore_into(data_dir, from, force).await;
    if result.is_err() && created_target {
        // Leave the filesystem as we found it when the archive is rejected.
        let _ = fs::remove_dir(data_dir);
    }
    result
}

async fn restore_into(
    data_dir: &Path,
    from: &Path,
    force: bool,
) -> Result<RestoreSummary, BackupError> {
    let non_empty = fs::read_dir(data_dir)?.next().is_some();
    if non_empty && !force {
        return Err(BackupError::TargetNotEmpty(data_dir.to_path_buf()));
    }

    // The staging tree must be on the same filesystem as the target: the data
    // directory is commonly a mount point, and its parent may be a different
    // filesystem or read-only (for example /data inside the container image).
    let staging = tempfile::Builder::new()
        .prefix(".lethe-restore-")
        .tempdir_in(data_dir)?;

    let file = File::open(from)?;
    let decoder = GzDecoder::new(file);
    let mut archive = Archive::new(decoder);
    let mut manifest_seen = false;
    let mut database_seen = false;
    let mut blob_count = 0u64;

    for entry in archive.entries().map_err(archive_error)? {
        let mut entry = entry.map_err(archive_error)?;
        let path = entry.path().map_err(archive_error)?.into_owned();
        let destination = staging.path().join(&path);

        match entry.header().entry_type() {
            EntryType::Directory => {
                validate_directory_path(&path)?;
                fs::create_dir_all(&destination)?;
            }
            EntryType::Regular => {
                validate_file_path(&path)?;
                if path == Path::new(MANIFEST_FILE) {
                    if manifest_seen {
                        return Err(invalid_archive("manifest appears more than once"));
                    }
                    manifest_seen = true;
                } else if path == Path::new(DATABASE_FILE) {
                    if database_seen {
                        return Err(invalid_archive("database appears more than once"));
                    }
                    database_seen = true;
                } else {
                    blob_count += 1;
                }

                if destination.exists() {
                    return Err(invalid_archive(format!(
                        "{} appears more than once",
                        path.display()
                    )));
                }
                if let Some(parent) = destination.parent() {
                    fs::create_dir_all(parent)?;
                }
                entry.unpack(&destination).map_err(archive_error)?;
            }
            _ => {
                return Err(invalid_archive("archive contains a link or special file"));
            }
        }
    }

    if !manifest_seen {
        return Err(invalid_archive("manifest is missing"));
    }
    if !database_seen {
        return Err(invalid_archive("database is missing"));
    }

    let manifest_bytes = fs::read(staging.path().join(MANIFEST_FILE))?;
    let manifest: Manifest = serde_json::from_slice(&manifest_bytes)
        .map_err(|error| invalid_archive(format!("could not read manifest: {error}")))?;
    if manifest.format_version != BACKUP_FORMAT_VERSION {
        return Err(invalid_archive(format!(
            "unsupported backup format {}",
            manifest.format_version
        )));
    }
    if manifest.schema_version < 1 || manifest.schema_version > SCHEMA_VERSION {
        return Err(invalid_archive(format!(
            "schema version {} is not supported by this binary ({SCHEMA_VERSION})",
            manifest.schema_version
        )));
    }
    if manifest.blob_count != blob_count {
        return Err(invalid_archive(format!(
            "manifest lists {} blobs but the archive contains {blob_count}",
            manifest.blob_count
        )));
    }

    let restored = Db::connect_read_only(staging.path()).await?;
    let actual_schema = restored.schema_version().await?;
    if actual_schema != Some(manifest.schema_version) {
        return Err(invalid_archive(format!(
            "manifest schema {} does not match the database schema {:?}",
            manifest.schema_version, actual_schema
        )));
    }
    drop(restored);

    if force {
        for name in [
            "lethe.db",
            "lethe.db-wal",
            "lethe.db-shm",
            "blobs",
            "uploads",
        ] {
            let path = data_dir.join(name);
            if path.is_dir() {
                fs::remove_dir_all(&path)?;
            } else if path.exists() {
                fs::remove_file(&path)?;
            }
        }
    }

    fs::rename(
        staging.path().join(DATABASE_FILE),
        data_dir.join(DATABASE_FILE),
    )?;
    let restored_blobs = staging.path().join(BLOB_DIR);
    if restored_blobs.is_dir() {
        fs::rename(restored_blobs, data_dir.join(BLOB_DIR))?;
    } else {
        fs::create_dir_all(data_dir.join(BLOB_DIR))?;
    }
    fs::create_dir_all(data_dir.join("uploads"))?;
    fs::create_dir_all(data_dir.join("backups"))?;

    Ok(RestoreSummary {
        schema_version: manifest.schema_version,
        blob_count,
    })
}

fn validate_file_path(path: &Path) -> Result<(), BackupError> {
    validate_normal_path(path)?;
    if path == Path::new(MANIFEST_FILE) || path == Path::new(DATABASE_FILE) {
        return Ok(());
    }
    validate_blob_path(path)
}

fn validate_directory_path(path: &Path) -> Result<(), BackupError> {
    validate_normal_path(path)?;
    if path == Path::new(BLOB_DIR) || path.starts_with(BLOB_DIR) {
        return Ok(());
    }
    Err(invalid_archive(format!(
        "unexpected directory {}",
        path.display()
    )))
}

fn validate_blob_path(path: &Path) -> Result<(), BackupError> {
    let relative = path
        .strip_prefix(BLOB_DIR)
        .map_err(|_| invalid_archive(format!("{} is not a blob file", path.display())))?;
    let parts: Vec<&OsStr> = relative.iter().collect();
    if parts.len() != 3 {
        return Err(invalid_archive(format!(
            "blob path {} does not use the sharded layout",
            path.display()
        )));
    }

    let first = parts[0]
        .to_str()
        .ok_or_else(|| invalid_archive("blob path is not UTF-8"))?;
    let second = parts[1]
        .to_str()
        .ok_or_else(|| invalid_archive("blob path is not UTF-8"))?;
    let hash = parts[2]
        .to_str()
        .ok_or_else(|| invalid_archive("blob path is not UTF-8"))?;

    if !is_sha256(hash) || first != &hash[..2] || second != &hash[2..4] {
        return Err(invalid_archive(format!(
            "blob path {} does not match its hash",
            path.display()
        )));
    }
    Ok(())
}

fn validate_normal_path(path: &Path) -> Result<(), BackupError> {
    if path.as_os_str().is_empty() {
        return Err(invalid_archive("archive contains an empty path"));
    }
    if !path
        .components()
        .all(|component| matches!(component, Component::Normal(_)))
    {
        return Err(invalid_archive(format!(
            "archive path {} is unsafe",
            path.display()
        )));
    }
    Ok(())
}

fn archive_error(error: impl fmt::Display) -> BackupError {
    BackupError::Archive(error.to_string())
}

fn invalid_archive(message: impl Into<String>) -> BackupError {
    BackupError::InvalidArchive(message.into())
}
