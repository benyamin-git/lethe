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

`LETHE_DATA_DIR` contains `lethe.db`, `blobs/`, `uploads/` and `backups/`. Treat
the whole directory as one unit: back it up together, restore it into an empty
directory, and never edit the database by hand.
