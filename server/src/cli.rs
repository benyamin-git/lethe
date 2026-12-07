use std::path::PathBuf;

use clap::builder::NonEmptyStringValueParser;
use clap::{Parser, Subcommand};
use uuid::Uuid;

use crate::auth::{list_devices, mint_token, revoke_device};
use crate::backup;
use crate::blobs::BlobStore;
use crate::config::Config;
use crate::db::Db;
use crate::gc;
use crate::models::now_rfc3339;

/// Command line for the Lethe sync server.
#[derive(Debug, Parser)]
#[command(
    name = "lethe-server",
    version,
    about = "Self-hosted sync server for Lethe"
)]
pub struct Cli {
    #[command(subcommand)]
    pub command: Option<Command>,
}

#[derive(Debug, Subcommand)]
pub enum Command {
    /// Run the HTTP server (the default when no subcommand is given)
    Serve,
    /// Manage per-device access tokens
    Token {
        #[command(subcommand)]
        command: TokenCommand,
    },
    /// Write a consistent SQLite and blob backup archive
    Backup {
        /// Destination .tar.gz path
        #[arg(long)]
        out: PathBuf,
    },
    /// Restore a backup archive into the data directory
    Restore {
        /// Source .tar.gz path
        #[arg(long)]
        from: PathBuf,
        /// Replace an existing database and blob tree
        #[arg(long)]
        force: bool,
    },
    /// Purge expired uploads, expired trash and old unreferenced blobs
    Gc,
    /// Validate the schema and blob files without writing anything
    Doctor,
}

#[derive(Debug, Subcommand)]
pub enum TokenCommand {
    /// Mint a token for a device; the token is printed exactly once
    Create {
        #[arg(long, value_parser = NonEmptyStringValueParser::new())]
        name: String,
    },
    /// List device ids and metadata, never tokens
    List,
    /// Revoke a device token
    Revoke { id: Uuid },
}

/// Runs a token subcommand against the configured data directory.
pub async fn run_token(
    command: TokenCommand,
    config: &Config,
) -> Result<(), Box<dyn std::error::Error>> {
    let db = Db::connect(&config.data_dir).await?;
    db.migrate().await?;

    match command {
        TokenCommand::Create { name } => {
            let (device, token) = mint_token(&db, &name).await?;
            println!("device id: {}", device.id);
            println!("token: {token}");
            println!("Store this token now; it is not shown again.");
        }
        TokenCommand::List => {
            let devices = list_devices(&db).await?;
            if devices.is_empty() {
                println!("no devices");
            }
            for device in devices {
                println!(
                    "{}  name={}  created={}  last_seen={}  revoked={}",
                    device.id,
                    device.name,
                    device.created_at,
                    device.last_seen_at.as_deref().unwrap_or("never"),
                    device.revoked_at.as_deref().unwrap_or("no"),
                );
            }
        }
        TokenCommand::Revoke { id } => {
            if revoke_device(&db, id).await? {
                println!("revoked {id}");
            } else {
                return Err(format!("device {id} not found or already revoked").into());
            }
        }
    }

    Ok(())
}

/// Writes a backup archive.
pub async fn run_backup(config: &Config, out: PathBuf) -> Result<(), Box<dyn std::error::Error>> {
    let summary = backup::backup(config, &out).await?;
    println!("backup: {}", summary.path.display());
    println!("schema_version: {}", summary.schema_version);
    println!("blobs: {}", summary.blob_count);
    Ok(())
}

/// Restores a backup archive.
pub async fn run_restore(
    config: &Config,
    from: PathBuf,
    force: bool,
) -> Result<(), Box<dyn std::error::Error>> {
    let summary = backup::restore(config, &from, force).await?;
    println!("restored: {}", from.display());
    println!("schema_version: {}", summary.schema_version);
    println!("blobs: {}", summary.blob_count);
    Ok(())
}

/// Runs one garbage-collection pass.
pub async fn run_gc(config: &Config) -> Result<(), Box<dyn std::error::Error>> {
    let db = Db::connect(&config.data_dir).await?;
    db.migrate().await?;
    let store = BlobStore::from_data_dir(&config.data_dir);
    store.ensure_dirs().await?;

    let counts = gc::purge(&db, &store, &now_rfc3339(), config.trash_days).await?;
    println!("uploads_removed: {}", counts.uploads);
    println!("trash_removed: {}", counts.trash);
    println!("unreferenced_removed: {}", counts.blobs);
    Ok(())
}

/// Prints a read-only health report and returns whether everything is healthy.
pub async fn run_doctor(config: &Config) -> Result<bool, Box<dyn std::error::Error>> {
    let report = gc::doctor(config).await?;
    match report.schema_version {
        Some(version) => println!("schema_version: {version}"),
        None => println!("schema_version: missing"),
    }
    println!(
        "expected_schema_version: {}",
        report.expected_schema_version
    );
    println!("referenced_blobs: {}", report.referenced_blobs);
    println!("missing_blobs: {}", report.missing_blobs.len());
    for hash in &report.missing_blobs {
        println!("missing: {hash}");
    }
    println!("unreferenced_files: {}", report.unreferenced_files);
    println!("free_bytes: {}", report.free_bytes);
    println!("status: {}", if report.healthy { "ok" } else { "problem" });
    Ok(report.healthy)
}
