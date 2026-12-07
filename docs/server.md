# Lethe sync server

The optional sync server keeps one library in sync across your devices. It is a
single Rust process with a SQLite database and a data directory. TLS terminates
outside the container (Tailscale, a reverse proxy, or an HTTPS terminator);
plain HTTP works but the app warns before you save it.

This document grows with the server. The full deployment, backup and upgrade
guide lands with the release.

## Quick start

```sh
docker compose -f server/docker-compose.yml up -d
curl -fsS http://127.0.0.1:7412/health
```

The container listens on `8080`; the documented host port is `7412`.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `LETHE_BIND` | `0.0.0.0:8080` | Bind address inside the container |
| `LETHE_DATA_DIR` | `/data` | Database, blobs, uploads and backups |
| `LETHE_LOG` | `info` | `tracing` filter |
| `LETHE_MAX_FILE_BYTES` | `1073741824` (1 GiB) | Per-file limit |
| `LETHE_QUOTA_BYTES` | unset | Optional total blob quota |
| `LETHE_TRASH_DAYS` | `30` | Blob and upload trash recovery window |
| `LETHE_PUBLIC_URL` | unset | Optional display URL for docs and status |

## Endpoints

- `GET /health` — liveness and readiness, used by the container healthcheck.
- `GET /version` — server version and API version.
- Application endpoints live under `/api/v1` and require a device token.

## Data

`LETHE_DATA_DIR` contains `lethe.db`, `blobs/`, `uploads/`, and `backups/`.
Treat the whole directory as one unit: back it up together, restore it into an
empty directory, and never edit the database by hand.

## Backup and restore

The server binary includes offline maintenance commands. Run them against the
same `LETHE_DATA_DIR` the server uses, and stop the server first (or accept that
the backup is a point-in-time snapshot; it is consistent, but any writes after
it starts are not included).

```sh
# Write a gzipped archive with manifest.json, a SQLite snapshot and blobs/.
lethe-server backup --out /backups/lethe-$(date +%F).tar.gz

# Restore into a new, empty data directory.
lethe-server restore --from /backups/lethe-2026-12-07.tar.gz

# Replace an existing database and blob tree in place.
lethe-server restore --from /backups/lethe-2026-12-07.tar.gz --force
```

A restore refuses a non-empty target without `--force`. The archive is
validated before anything is moved into place: the manifest, schema version,
entry paths, and blob sharding must all match, and the target database is opened
read-only to confirm its schema version. The archive includes device tokens, so
keep it as private as the data directory itself.

## Garbage collection and health checks

```sh
# Purge expired upload sessions, expired blob trash, and old unreferenced blobs.
lethe-server gc

# Read-only check: schema version, referenced/missing blobs, free space.
lethe-server doctor
```

`serve` runs the same purge at startup and every 24 hours. Expired upload
sessions disappear after 24 hours; blob trash is kept for `LETHE_TRASH_DAYS`
(30 by default) unless a live track references the blob again. `doctor` exits
non-zero when a referenced blob file is missing, making it suitable for a cron
or monitoring check:

```sh
lethe-server doctor || notify-send "Lethe server needs attention"
```
