use std::fs::File;
use std::io::Read;
use std::path::Path;

use axum::body::Body;
use axum::http::header::AUTHORIZATION;
use axum::http::{Request, StatusCode};
use flate2::Compression;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use http_body_util::BodyExt;
use lethe_server::app;
use lethe_server::auth::mint_token;
use lethe_server::backup::{self, Manifest};
use lethe_server::config::Config;
use lethe_server::gc;
use lethe_server::models::now_rfc3339;
use lethe_server::state::AppState;
use serde_json::Value;
use sha2::{Digest, Sha256};
use tar::{Archive, Builder, Header};
use tempfile::TempDir;
use tower::ServiceExt;
use uuid::Uuid;

async fn fixture() -> (AppState, TempDir, String) {
    let dir = tempfile::tempdir().expect("temp dir");
    let config = config_for(dir.path());
    let state = AppState::new(config).await.expect("state");
    let (_, token) = mint_token(&state.db, "Backup Test").await.expect("token");
    (state, dir, token)
}

fn config_for(dir: &Path) -> Config {
    Config::from_vars(vec![(
        "LETHE_DATA_DIR".to_string(),
        dir.to_string_lossy().into_owned(),
    )])
    .expect("config")
}

fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut hex = String::with_capacity(digest.len() * 2);
    for byte in digest {
        use std::fmt::Write;
        write!(&mut hex, "{byte:02x}").expect("hex");
    }
    hex
}

fn write_blob_file(state: &AppState, hash: &str, content: &[u8]) {
    let path = state.blobs.path_for(hash);
    std::fs::create_dir_all(path.parent().expect("parent")).expect("blob dir");
    std::fs::write(path, content).expect("blob file");
}

async fn insert_blob(state: &AppState, hash: &str, size: i64, created_at: &str) {
    sqlx::query("INSERT INTO blobs (hash, size, media_type, created_at) VALUES (?, ?, 'audio', ?)")
        .bind(hash)
        .bind(size)
        .bind(created_at)
        .execute(state.db.pool())
        .await
        .expect("blob row");
}

struct Seeded {
    hash: String,
}

async fn seed(state: &AppState, device_id: Uuid, content: &[u8]) -> Seeded {
    let hash = sha256_hex(content);
    write_blob_file(state, &hash, content);
    let now = now_rfc3339();
    insert_blob(state, &hash, content.len() as i64, &now).await;

    let track_id = Uuid::new_v4();
    sqlx::query(
        "INSERT INTO tracks (id, title, artist, album, album_artist, duration_ms, format, \
         relative_path, file_size, blob_hash, created_at, updated_at, revision) \
         VALUES (?, 'Song', 'Artist', 'Album', 'Album Artist', 180000, 'flac', \
         'Artist/Album/Song.flac', ?, ?, ?, ?, 1)",
    )
    .bind(track_id.to_string())
    .bind(content.len() as i64)
    .bind(&hash)
    .bind(&now)
    .bind(&now)
    .execute(state.db.pool())
    .await
    .expect("track");

    let playlist_id = Uuid::new_v4();
    sqlx::query(
        "INSERT INTO playlists (id, name, created_at, updated_at, revision) \
         VALUES (?, 'Mix', ?, ?, 2)",
    )
    .bind(playlist_id.to_string())
    .bind(&now)
    .bind(&now)
    .execute(state.db.pool())
    .await
    .expect("playlist");

    sqlx::query(
        "INSERT INTO playlist_items (id, playlist_id, track_id, position, added_at) \
         VALUES (?, ?, ?, 0, ?)",
    )
    .bind(Uuid::new_v4().to_string())
    .bind(playlist_id.to_string())
    .bind(track_id.to_string())
    .bind(&now)
    .execute(state.db.pool())
    .await
    .expect("playlist item");

    let event_id = Uuid::new_v4();
    sqlx::query(
        "INSERT INTO play_events (id, track_id, device_id, played_at, offset_minutes, \
         duration_ms, listened_ms, completed, skipped, title_snapshot, artist_snapshot, \
         album_snapshot, created_at, revision) \
         VALUES (?, ?, ?, ?, 0, 180000, 120000, 0, 0, 'Song', 'Artist', 'Album', ?, 3)",
    )
    .bind(event_id.to_string())
    .bind(track_id.to_string())
    .bind(device_id.to_string())
    .bind(&now)
    .bind(&now)
    .execute(state.db.pool())
    .await
    .expect("play event");

    Seeded { hash }
}

fn archive_entries(path: &Path) -> Vec<String> {
    let file = File::open(path).expect("archive");
    let decoder = GzDecoder::new(file);
    let mut archive = Archive::new(decoder);
    archive
        .entries()
        .expect("entries")
        .map(|entry| {
            entry
                .expect("entry")
                .path()
                .expect("path")
                .to_string_lossy()
                .into_owned()
        })
        .collect()
}

fn read_manifest(path: &Path) -> Manifest {
    let file = File::open(path).expect("archive");
    let decoder = GzDecoder::new(file);
    let mut archive = Archive::new(decoder);
    for entry in archive.entries().expect("entries") {
        let mut entry = entry.expect("entry");
        if entry.path().expect("path") == Path::new("manifest.json") {
            let mut bytes = Vec::new();
            entry.read_to_end(&mut bytes).expect("manifest bytes");
            return serde_json::from_slice(&bytes).expect("manifest json");
        }
    }
    panic!("manifest missing");
}

fn write_traversal_archive(path: &Path) {
    let file = File::create(path).expect("archive file");
    let encoder = GzEncoder::new(file, Compression::default());
    let mut builder = Builder::new(encoder);
    let mut header = Header::new_gnu();
    header.set_size(1);
    header.set_mode(0o644);
    header.set_mtime(0);
    let name = b"../escape.txt";
    header.as_old_mut().name[..name.len()].copy_from_slice(name);
    header.set_cksum();
    builder
        .append(&header, b"x".as_slice())
        .expect("evil entry");
    let encoder = builder.into_inner().expect("tar");
    encoder.finish().expect("gzip");
}

async fn count(state: &AppState, table: &str) -> i64 {
    let sql = match table {
        "tracks" => "SELECT COUNT(*) FROM tracks",
        "playlists" => "SELECT COUNT(*) FROM playlists",
        "playlist_items" => "SELECT COUNT(*) FROM playlist_items",
        "play_events" => "SELECT COUNT(*) FROM play_events",
        "devices" => "SELECT COUNT(*) FROM devices",
        "blobs" => "SELECT COUNT(*) FROM blobs",
        other => panic!("unexpected table {other}"),
    };
    sqlx::query_scalar(sql)
        .fetch_one(state.db.pool())
        .await
        .expect("count")
}

async fn status(state: &AppState, token: &str) -> Value {
    let response = app(state.clone())
        .oneshot(
            Request::get("/api/v1/status")
                .header(AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await
        .expect("status");
    assert_eq!(response.status(), StatusCode::OK);
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    serde_json::from_slice(&bytes).expect("status json")
}

#[tokio::test]
async fn backup_and_restore_round_trip_database_and_blobs() {
    let (state, dir, token) = fixture().await;
    let device: String = sqlx::query_scalar("SELECT id FROM devices LIMIT 1")
        .fetch_one(state.db.pool())
        .await
        .expect("device id");
    let seeded = seed(
        &state,
        Uuid::parse_str(&device).unwrap(),
        b"round trip audio",
    )
    .await;

    let archive = dir.path().join("backup.tar.gz");
    let summary = backup::backup(state.config.as_ref(), &archive)
        .await
        .expect("backup");
    assert_eq!(summary.schema_version, 2);
    assert_eq!(summary.blob_count, 1);
    assert_eq!(summary.path, archive);

    let entries = archive_entries(&archive);
    assert!(entries.contains(&"manifest.json".to_string()));
    assert!(entries.contains(&"lethe.db".to_string()));
    let sharded = format!(
        "blobs/{}/{}/{}",
        &seeded.hash[..2],
        &seeded.hash[2..4],
        seeded.hash
    );
    assert!(entries.contains(&sharded), "{entries:?}");

    let manifest = read_manifest(&archive);
    assert_eq!(manifest.format_version, backup::BACKUP_FORMAT_VERSION);
    assert_eq!(manifest.schema_version, 2);
    assert_eq!(manifest.blob_count, 1);
    assert_eq!(manifest.server_version, env!("CARGO_PKG_VERSION"));
    assert!(!manifest.created_at.is_empty());

    let target_parent = tempfile::tempdir().expect("target parent");
    let target = target_parent.path().join("restored");
    let restored = backup::restore_to(&target, &archive, false)
        .await
        .expect("restore");
    assert_eq!(restored.schema_version, 2);
    assert_eq!(restored.blob_count, 1);

    let restored_state = AppState::new(config_for(&target))
        .await
        .expect("restored state");
    assert_eq!(count(&restored_state, "tracks").await, 1);
    assert_eq!(count(&restored_state, "playlists").await, 1);
    assert_eq!(count(&restored_state, "playlist_items").await, 1);
    assert_eq!(count(&restored_state, "play_events").await, 1);
    assert_eq!(count(&restored_state, "devices").await, 1);
    assert_eq!(count(&restored_state, "blobs").await, 1);

    let restored_blob =
        std::fs::read(restored_state.blobs.path_for(&seeded.hash)).expect("restored blob");
    assert_eq!(restored_blob, b"round trip audio");

    let body = status(&restored_state, &token).await;
    assert_eq!(body["tracks"], 1);
    assert_eq!(body["playlists"], 1);
    assert_eq!(body["play_events"], 1);
    assert_eq!(body["devices"], 1);
    assert_eq!(body["storage_used_bytes"], 16);
}

#[tokio::test]
async fn corrupt_and_traversal_archives_are_rejected() {
    let (state, dir, _token) = fixture().await;
    let good = dir.path().join("good.tar.gz");
    backup::backup(state.config.as_ref(), &good)
        .await
        .expect("backup");

    let corrupt = dir.path().join("corrupt.tar.gz");
    std::fs::write(&corrupt, b"this is not a gzip stream").expect("corrupt file");
    let parent = tempfile::tempdir().expect("parent");
    let target = parent.path().join("target");
    let error = backup::restore_to(&target, &corrupt, false)
        .await
        .expect_err("corrupt archive");
    assert!(
        format!("{error}").contains("archive"),
        "unexpected error: {error}"
    );
    assert!(!target.exists());

    let evil = dir.path().join("evil.tar.gz");
    write_traversal_archive(&evil);
    let error = backup::restore_to(&target, &evil, false)
        .await
        .expect_err("traversal archive");
    assert!(
        format!("{error}").contains("unsafe"),
        "unexpected error: {error}"
    );
    assert!(!parent.path().join("escape.txt").exists());
}

#[cfg(unix)]
#[tokio::test]
async fn restore_works_when_the_parent_directory_is_read_only() {
    use std::os::unix::fs::PermissionsExt;

    let (state, dir, _token) = fixture().await;
    let archive = dir.path().join("backup.tar.gz");
    backup::backup(state.config.as_ref(), &archive)
        .await
        .expect("backup");

    let root = tempfile::tempdir().expect("root");
    let target = root.path().join("data");
    std::fs::create_dir(&target).expect("empty target");
    let original = std::fs::metadata(root.path())
        .expect("metadata")
        .permissions();
    std::fs::set_permissions(root.path(), std::fs::Permissions::from_mode(0o555))
        .expect("read-only root");

    let result = backup::restore_to(&target, &archive, false).await;

    std::fs::set_permissions(root.path(), original).expect("restore permissions");
    let restored = result.expect("restore with a read-only parent");
    assert_eq!(restored.schema_version, 2);
    assert!(target.join("lethe.db").exists());
}

#[tokio::test]
async fn non_empty_target_requires_force() {
    let (state, dir, _token) = fixture().await;
    let archive = dir.path().join("backup.tar.gz");
    backup::backup(state.config.as_ref(), &archive)
        .await
        .expect("backup");

    let parent = tempfile::tempdir().expect("parent");
    let target = parent.path().join("target");
    std::fs::create_dir_all(&target).expect("target");
    std::fs::write(target.join("keep.txt"), b"keep").expect("keep");

    let error = backup::restore_to(&target, &archive, false)
        .await
        .expect_err("non-empty target");
    assert!(
        matches!(error, backup::BackupError::TargetNotEmpty(_)),
        "unexpected error: {error}"
    );
    assert!(target.join("keep.txt").exists());
    assert!(!target.join("lethe.db").exists());

    backup::restore_to(&target, &archive, true)
        .await
        .expect("forced restore");
    assert!(target.join("lethe.db").exists());
    assert!(target.join("keep.txt").exists());
    assert!(target.join("blobs").is_dir());
    assert!(target.join("uploads").is_dir());
}

#[tokio::test]
async fn doctor_reports_a_missing_referenced_blob_and_exits_non_zero() {
    let (state, _dir, token) = fixture().await;
    let device: String = sqlx::query_scalar("SELECT id FROM devices LIMIT 1")
        .fetch_one(state.db.pool())
        .await
        .expect("device id");
    let seeded = seed(&state, Uuid::parse_str(&device).unwrap(), b"missing soon").await;

    std::fs::remove_file(state.blobs.path_for(&seeded.hash)).expect("remove blob");

    let report = gc::doctor(state.config.as_ref()).await.expect("doctor");
    assert_eq!(report.schema_version, Some(2));
    assert_eq!(report.referenced_blobs, 1);
    assert_eq!(report.missing_blobs, vec![seeded.hash.clone()]);
    assert!(!report.healthy);

    let data_dir = state.config.data_dir.clone();
    drop(state);

    let output = std::process::Command::new(env!("CARGO_BIN_EXE_lethe-server"))
        .arg("doctor")
        .env("LETHE_DATA_DIR", &data_dir)
        .env("LETHE_LOG", "warn")
        .output()
        .expect("doctor process");
    assert!(!output.status.success());
    let stdout = String::from_utf8_lossy(&output.stdout);
    assert!(stdout.contains("missing_blobs: 1"), "{stdout}");
    assert!(stdout.contains("status: problem"), "{stdout}");
    assert!(String::from_utf8_lossy(&output.stderr).is_empty());

    let _ = token;
}

#[tokio::test]
async fn daily_purge_removes_expired_trash_with_a_fake_clock() {
    let (state, _dir, _token) = fixture().await;
    let old = "2000-01-01T00:00:00Z";

    // Expired trash with no live reference: removed.
    let expired = b"expired blob";
    let expired_hash = sha256_hex(expired);
    write_blob_file(&state, &expired_hash, expired);
    insert_blob(&state, &expired_hash, expired.len() as i64, old).await;
    sqlx::query(
        "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
         VALUES (?, 'track_deleted', ?, '2000-01-02T00:00:00Z')",
    )
    .bind(&expired_hash)
    .bind(old)
    .execute(state.db.pool())
    .await
    .expect("expired trash");

    // Expired trash that is still referenced by a live track: kept.
    let live = b"live blob";
    let live_hash = sha256_hex(live);
    write_blob_file(&state, &live_hash, live);
    insert_blob(&state, &live_hash, live.len() as i64, old).await;
    let track_id = Uuid::new_v4();
    let now = now_rfc3339();
    sqlx::query(
        "INSERT INTO tracks (id, title, artist, album, album_artist, duration_ms, format, \
         relative_path, file_size, blob_hash, created_at, updated_at, revision) \
         VALUES (?, 'Live', 'Artist', 'Album', 'Album Artist', 1000, 'flac', \
         'live.flac', ?, ?, ?, ?, 1)",
    )
    .bind(track_id.to_string())
    .bind(live.len() as i64)
    .bind(&live_hash)
    .bind(&now)
    .bind(&now)
    .execute(state.db.pool())
    .await
    .expect("live track");
    sqlx::query(
        "INSERT INTO blob_trash (hash, reason, deleted_at, purge_after) \
         VALUES (?, 'track_deleted', ?, '2000-01-02T00:00:00Z')",
    )
    .bind(&live_hash)
    .bind(old)
    .execute(state.db.pool())
    .await
    .expect("live trash");

    // Old unreferenced blob: removed. Fresh unreferenced blob: kept.
    let old_unreferenced = b"old unreferenced";
    let old_hash = sha256_hex(old_unreferenced);
    write_blob_file(&state, &old_hash, old_unreferenced);
    insert_blob(&state, &old_hash, old_unreferenced.len() as i64, old).await;

    let fresh_unreferenced = b"fresh unreferenced";
    let fresh_hash = sha256_hex(fresh_unreferenced);
    write_blob_file(&state, &fresh_hash, fresh_unreferenced);
    insert_blob(
        &state,
        &fresh_hash,
        fresh_unreferenced.len() as i64,
        "2000-01-20T00:00:00Z",
    )
    .await;

    let counts = gc::purge(&state.db, &state.blobs, "2000-02-01T00:00:00Z", 30)
        .await
        .expect("purge");
    assert_eq!(counts.uploads, 0);
    assert_eq!(counts.trash, 1);
    assert_eq!(counts.blobs, 1);

    assert!(!state.blobs.path_for(&expired_hash).exists());
    assert!(!state.blobs.path_for(&old_hash).exists());
    assert!(state.blobs.path_for(&live_hash).exists());
    assert!(state.blobs.path_for(&fresh_hash).exists());

    let blobs: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blobs")
        .fetch_one(state.db.pool())
        .await
        .expect("blobs");
    assert_eq!(blobs, 2);
    let trash: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM blob_trash")
        .fetch_one(state.db.pool())
        .await
        .expect("trash");
    assert_eq!(trash, 1);
}
