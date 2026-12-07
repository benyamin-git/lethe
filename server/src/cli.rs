use clap::builder::NonEmptyStringValueParser;
use clap::{Parser, Subcommand};
use uuid::Uuid;

use crate::auth::{list_devices, mint_token, revoke_device};
use crate::config::Config;
use crate::db::Db;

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
