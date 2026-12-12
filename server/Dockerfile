# syntax=docker/dockerfile:1

FROM rust:1.98-bookworm AS builder
ARG TARGETARCH
WORKDIR /src
COPY Cargo.toml Cargo.lock ./
COPY migrations ./migrations
COPY src ./src
# Keep the Cargo registry and target directory across builds so retries and CI
# cache hits do not recompile every dependency. The caches are per platform:
# a shared registry cache races when buildx builds amd64 and arm64 in parallel,
# and a shared target cache would mix artifacts from both architectures. The
# binary must be copied out of the cache mount because cache mounts are not part
# of the build layer.
RUN --mount=type=cache,id=cargo-registry-${TARGETARCH},target=/usr/local/cargo/registry \
    --mount=type=cache,id=cargo-target-${TARGETARCH},target=/src/target \
    cargo build --release --locked \
    && cp target/release/lethe-server /usr/local/bin/lethe-server

FROM debian:bookworm-slim AS runtime
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 lethe \
    && useradd --system --uid 10001 --gid lethe --home-dir /data --shell /usr/sbin/nologin lethe \
    && mkdir -p /data \
    && chown lethe:lethe /data

COPY --from=builder /usr/local/bin/lethe-server /usr/local/bin/lethe-server

ENV LETHE_BIND=0.0.0.0:8080 \
    LETHE_DATA_DIR=/data

VOLUME ["/data"]
EXPOSE 8080

USER lethe

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/health || exit 1

ENTRYPOINT ["lethe-server"]
