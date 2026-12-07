use std::net::SocketAddr;
use std::time::Duration;

use clap::Parser;
use lethe_server::cli::{Cli, Command, run_backup, run_doctor, run_gc, run_restore, run_token};
use lethe_server::config::Config;
use lethe_server::models::now_rfc3339;
use lethe_server::state::AppState;
use lethe_server::{app, db, gc};
use tokio::net::TcpListener;
use tracing_subscriber::EnvFilter;

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let cli = Cli::parse();
    let config = Config::from_env()?;

    match cli.command.unwrap_or(Command::Serve) {
        Command::Serve => serve(config).await,
        Command::Token { command } => run_token(command, &config).await,
        Command::Backup { out } => run_backup(&config, out).await,
        Command::Restore { from, force } => run_restore(&config, from, force).await,
        Command::Gc => run_gc(&config).await,
        Command::Doctor => {
            let healthy = run_doctor(&config).await?;
            if !healthy {
                std::process::exit(1);
            }
            Ok(())
        }
    }
}

async fn serve(config: Config) -> Result<(), Box<dyn std::error::Error>> {
    let bind = config.bind;

    tracing_subscriber::fmt()
        .with_env_filter(EnvFilter::try_new(&config.log).unwrap_or_else(|_| EnvFilter::new("info")))
        .init();

    let state = AppState::new(config).await?;
    tracing::info!(schema_version = db::SCHEMA_VERSION, "database ready");

    purge_once(&state).await;
    spawn_daily_purge(state.clone());

    let listener = TcpListener::bind(bind).await?;
    tracing::info!(%bind, "lethe server listening");

    axum::serve(
        listener,
        app(state).into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(shutdown_signal())
    .await?;

    Ok(())
}

async fn purge_once(state: &AppState) {
    match gc::purge(
        &state.db,
        &state.blobs,
        &now_rfc3339(),
        state.config.trash_days,
    )
    .await
    {
        Ok(counts) => tracing::info!(
            uploads = counts.uploads,
            trash = counts.trash,
            blobs = counts.blobs,
            "garbage collection finished"
        ),
        Err(error) => tracing::error!(%error, "garbage collection failed"),
    }
}

fn spawn_daily_purge(state: AppState) {
    tokio::spawn(async move {
        loop {
            tokio::time::sleep(Duration::from_secs(24 * 60 * 60)).await;
            purge_once(&state).await;
        }
    });
}

async fn shutdown_signal() {
    let _ = tokio::signal::ctrl_c().await;
}
