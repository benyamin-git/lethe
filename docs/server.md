# Lethe sync server

The optional sync server keeps one library in sync across your devices. It is a
single Rust process with a SQLite database and a data directory. TLS terminates
outside the container (Tailscale, a reverse proxy, or an HTTPS terminator);
plain HTTP works, but the app warns before you save it.

Everything here is optional: Lethe is fully usable offline without a server.

## Requirements

- Docker Engine with Compose v2, or a Rust 1.98 toolchain to run the binary
  directly.
- A host port for the server. The documented port is **7412**; the container
  listens on `8080`.
- A volume or directory for the data. It holds the database, blobs, uploads and
  backups.

## Quick start

```sh
# From the repository root. Build the image locally as lethe-server:test.
bash scripts/docker-build.sh test

# Or use the published image, which the compose file references by default.
docker compose -f server/docker-compose.yml up -d

curl -fsS http://127.0.0.1:7412/health
```

The compose file uses `ghcr.io/benyamin-git/lethe-server:latest`, maps
`7412:8080`, mounts the named `lethe-data` volume at `/data`, and restarts the
service unless it is stopped. Its healthcheck calls `/health` every 30 seconds.

To pin a specific build, change the image tag in `server/docker-compose.yml` or
run the same service with `LETHE_IMAGE`/your own compose override. Do not point
an older image at a data directory that a newer image has migrated.

### First run check

```sh
curl -fsS http://127.0.0.1:7412/health
# {"status":"ok","version":"0.5.0"}

curl -fsS http://127.0.0.1:7412/version
# {"version":"0.5.0","api":"v1"}
```

`/health` is what the container healthcheck calls. The app's About screen shows
the same server version, read from `/version`, once a server is connected. The
first start creates the database, applies the migrations and writes
`meta.server_id`; the volume must stay writable by uid/gid `10001`. Downloads
are on-device and do not require this server; a configured server only syncs
the resulting tracks and their optional `youtube_id`.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `LETHE_BIND` | `0.0.0.0:8080` | Bind address inside the container |
| `LETHE_DATA_DIR` | `/data` | Database, blobs, uploads and backups |
| `LETHE_LOG` | `info` | `tracing` filter |
| `LETHE_MAX_FILE_BYTES` | `1073741824` (1 GiB) | Per-file upload limit |
| `LETHE_QUOTA_BYTES` | unset | Optional total stored-blob quota |
| `LETHE_TRASH_DAYS` | `30` | Blob and upload trash recovery window |
| `LETHE_PUBLIC_URL` | unset | Optional display URL for docs and status |

Set variables in the compose `environment` block or with an `.env` file next to
the compose file. `LETHE_MAX_FILE_BYTES` and `LETHE_QUOTA_BYTES` are enforced
before a chunk is accepted; a full quota returns `413` with the current usage,
and the client leaves the upload queued.

The image runs as the non-root user `lethe` (uid/gid `10001`). The named volume
is created with the right ownership automatically. If you use a host bind mount
instead, create it and give it to `10001:10001`:

```sh
mkdir -p /srv/lethe && sudo chown -R 10001:10001 /srv/lethe
```

Then replace the `volumes:` entry with `/srv/lethe:/data`.

## Endpoints

- `GET /health` — liveness and readiness, used by the container healthcheck.
- `GET /version` — server version and API version.
- Application endpoints live under `/api/v1` and require a device token.

## Device tokens

Tokens are created per device, shown exactly once and stored only as a SHA-256
hash. The server never logs tokens. Create one before connecting the app:

```sh
docker compose -f server/docker-compose.yml exec lethe-server \
  lethe-server token create --name "Pixel"
```

Copy the printed token into the app's sync setup. List device ids and metadata
(never tokens) or revoke a lost device:

```sh
docker compose -f server/docker-compose.yml exec lethe-server lethe-server token list
docker compose -f server/docker-compose.yml exec lethe-server lethe-server token revoke <device-id>
```

Revoking a token returns `401` to that device. The app keeps local data, shows
“Reconnect this device”, and stops automatic retries until you save a new token.

## TLS, reverse proxies and Tailscale

The app should reach the server over HTTPS. Terminate TLS outside the
container; the server itself speaks plain HTTP.

**Caddy** (automatic certificates):

```caddyfile
lethe.example.com {
    reverse_proxy 127.0.0.1:7412
}
```

**nginx** (proxy headers and no buffering for uploads):

```nginx
server {
    listen 443 ssl http2;
    server_name lethe.example.com;

    client_max_body_size 16m;

    location / {
        proxy_pass http://127.0.0.1:7412;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_request_buffering off;
    }
}
```

**Tailscale** on the Docker host gives every device a private HTTPS name without
opening a port:

```sh
tailscale serve --bg 7412
# or, if the server must be reachable outside the tailnet:
# tailscale funnel 7412
```

Use the resulting `https://<host>.<tailnet>.ts.net` URL in the app. If you enter
a plain `http://` URL, the app shows a warning and asks you to confirm; do that
only on a trusted LAN.

## Backup and restore

Stop the service before an offline backup, or accept that the archive is a
point-in-time snapshot: it is internally consistent, but writes after it starts
are not included. The archive contains `manifest.json`, a SQLite snapshot and
the blob tree, and includes device tokens, so treat it like the data directory.

```sh
# Write the archive inside the volume.
docker compose -f server/docker-compose.yml exec lethe-server \
  lethe-server backup --out /data/backups/lethe-$(date +%F).tar.gz

# Copy it somewhere safe.
docker cp lethe-server:/data/backups/lethe-$(date +%F).tar.gz .
```

Restore into an empty data directory. With the compose service stopped, run a
one-off container against a fresh volume (or a new directory):

```sh
docker compose -f server/docker-compose.yml down
docker run --rm -v lethe-data:/data -v "$PWD:/backup:ro" \
  --entrypoint lethe-server ghcr.io/benyamin-git/lethe-server:latest \
  restore --from /backup/lethe-2026-12-07.tar.gz
docker compose -f server/docker-compose.yml up -d
```

A restore refuses a non-empty target unless you pass `--force`, which replaces
the database, blobs and uploads and leaves unrelated files alone. The archive
is fully validated before anything is moved into place: manifest, schema
version, safe paths, blob sharding and a read-only schema check. Restoring an
archive made by a newer schema with an older binary is refused.

You can also back up the whole volume with your normal host backup tooling while
the service is stopped; the CLI archive is the portable option.

## Garbage collection and health checks

```sh
# Purge expired uploads, expired trash and old unreferenced blobs.
docker compose -f server/docker-compose.yml exec lethe-server lethe-server gc

# Read-only check: schema, referenced/missing blobs, unreferenced files, free space.
docker compose -f server/docker-compose.yml exec lethe-server lethe-server doctor
```

`serve` runs the same purge at startup and every 24 hours. Upload sessions
expire after 24 hours. Blob trash is kept for `LETHE_TRASH_DAYS` (30 by default)
unless a live track references the blob again. `doctor` exits non-zero when the
schema is wrong or a referenced blob file is missing, so it can drive monitoring:

```sh
docker compose -f server/docker-compose.yml exec -T lethe-server \
  lethe-server doctor || notify-send "Lethe server needs attention"
```

## Upgrades and downgrades

Back up first, then pull and recreate:

```sh
docker compose -f server/docker-compose.yml exec lethe-server \
  lethe-server backup --out /data/backups/pre-upgrade.tar.gz
docker compose -f server/docker-compose.yml pull
docker compose -f server/docker-compose.yml up -d
docker compose -f server/docker-compose.yml exec lethe-server lethe-server doctor
```

Migrations are forward-only. A newer server upgrades the schema automatically;
after that, an older image may refuse to start or may corrupt data. There is no
downgrade path: restore the pre-upgrade archive into a fresh volume if you must
roll back. Read the release notes before crossing a schema version.

Schema 2 adds the favourite flag. Upgrade the server before installing an app
build that writes favourites: an older server ignores the field, so a later
pull can clear a heart. Back up before this upgrade — migrations are
forward-only, and an older server binary cannot open a schema-2 database, so
rolling back means restoring the archive into a fresh volume.

Schema 3 adds nullable `youtube_id` on tracks. Older payloads that omit the
field keep the server's stored value, while new payloads can attach or update
it. The upgrade is still forward-only: an older server cannot open a schema-3
database, so back up before upgrading and restore the pre-upgrade archive into
a fresh volume to downgrade.

The app database is forward-only too. Current builds use Room schema 6 and
app-data archive version 3; older app builds cannot open schema 6, so rolling
back the app requires clearing app data (which removes the local library) or
installing a build that understands the newer schema. Export an app-data ZIP
before upgrading.
