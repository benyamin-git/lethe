FROM rust:1.98-bookworm AS builder
WORKDIR /src
COPY Cargo.toml Cargo.lock ./
COPY migrations ./migrations
COPY src ./src
RUN cargo build --release --locked

FROM debian:bookworm-slim AS runtime
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 lethe \
    && useradd --system --uid 10001 --gid lethe --home-dir /data --shell /usr/sbin/nologin lethe \
    && mkdir -p /data \
    && chown lethe:lethe /data

COPY --from=builder /src/target/release/lethe-server /usr/local/bin/lethe-server

ENV LETHE_BIND=0.0.0.0:8080 \
    LETHE_DATA_DIR=/data

VOLUME ["/data"]
EXPOSE 8080

USER lethe

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/health || exit 1

ENTRYPOINT ["lethe-server"]
