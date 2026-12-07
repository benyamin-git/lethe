pub mod auth;
pub mod backup;
pub mod blobs;
pub mod cli;
pub mod config;
pub mod db;
pub mod error;
pub mod gc;
pub mod models;
pub mod routes;
pub mod state;
pub mod sync;

use axum::Router;
use state::AppState;

pub fn app(state: AppState) -> Router {
    routes::router().with_state(state)
}
