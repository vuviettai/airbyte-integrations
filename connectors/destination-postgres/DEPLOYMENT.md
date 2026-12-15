# destination-postgres — Build & Deployment Guide

This connector is Airbyte's official Direct Load `destination-postgres`, with one addition on
top: an optional **column-level AES-256-GCM encryption** feature (`column_encryption` in the
connector config), ported from the equivalent feature added to `destination-mysql` in this same
workspace. This document covers how to build, verify, and deploy the resulting Docker image.

## 1. Prerequisites

- Docker Desktop (or a Docker daemon) running locally, with `docker buildx` available.
- A full Airbyte OSS monorepo checkout somewhere in this workspace (at time of writing:
  `/Users/vuviettai/Workspace/reseach/airbyte/airbyte`) — the Gradle build depends on shared
  plugins and CDK modules that only exist inside that monorepo (referenced as Gradle project
  paths, not published artifacts — see `build.gradle`'s `implementation(project(...))` lines,
  and the `airbyte-bulk-connector`/`airbyte-connector-docker-convention` plugins, which are local
  `buildSrc/` code). The connector cannot be built standalone outside of it.
- This connector's only real copy of source lives inside that monorepo checkout, at
  `airbyte/airbyte-integrations/connectors/destination-postgres`. The path this workspace also
  exposes at `/Users/vuviettai/Workspace/reseach/airbyte/airbyte-integrations/connectors/destination-postgres`
  is a **symlink** into that same location (not a separate copy) — so editing or building through
  either path touches the exact same files. `scripts/build-image.sh` resolves the physical path
  (`pwd -P`) so it works correctly regardless of which path you invoke it from.
- SSH access to whatever host you intend to deploy to (no default host is baked into
  `deploy-image.sh` — pass it explicitly; see §3).
- Java/Gradle toolchain: none needed manually — `./gradlew` (the wrapper committed in the
  monorepo checkout) downloads everything required.

## 2. Build the image

```bash
cd airbyte-integrations/connectors/destination-postgres   # either path - see §1
./scripts/build-image.sh [version]
```

- `[version]` is optional; it defaults to the `dockerImageTag` currently set in `metadata.yaml`
  (at time of writing: `3.1.0`).
- Under the hood this runs
  `./gradlew :airbyte-integrations:connectors:destination-postgres:build` (compiles Kotlin, runs
  SpotBugs, builds the Docker image via the repo's `airbyte-connector-docker-convention` plugin),
  then does an explicit `docker buildx build --platform linux/amd64` pass and tags the result as
  both `airbyte/destination-postgres:dev` and `airbyte/destination-postgres:<version>`.
- Expect this to take a few minutes on a clean Gradle cache; it's fast on subsequent runs.

**Verify the image exists locally:**
```bash
docker images airbyte/destination-postgres
```

## 3. Deploy the image

```bash
./scripts/deploy-image.sh [version] <ssh_host_alias> [kind_node_container]
```

- `[version]` defaults to the `metadata.yaml` version; `<ssh_host_alias>` is required (or set
  `$DEPLOY_SSH_HOST`) — this connector has no pre-configured default deployment target.
- This does **not** use a Docker registry. It streams the image directly over SSH:
  `docker save <image> | gzip | ssh <host> 'gunzip | docker load'`.
- If Airbyte on that host runs via `abctl` (a `kind`/Kubernetes-in-Docker cluster), the script
  additionally imports the image into the kind control-plane node's containerd store (`ctr -n
  k8s.io images import`) — plain `docker load` on the host alone is not visible to pods running
  in that cluster. This step is skipped automatically if no matching container is found.
- The script verifies SSH connectivity first, and prints `docker images`/`crictl images` output
  from the remote host at the end so you can confirm the image landed.

## 4. Verify the deployed image works

Run the connector's `check` operation against a real Postgres instance reachable from wherever
the image will actually run:

```bash
# Start a throwaway Postgres for testing
docker run -d --name postgres-smoketest -e POSTGRES_PASSWORD=testpass \
  -e POSTGRES_DB=testdb -p 5433:5432 postgres:15

# config.json (adjust host/port/credentials for your real target)
cat > /tmp/postgres-config.json <<'EOF'
{
  "host": "host.docker.internal",
  "port": 5433,
  "database": "testdb",
  "schema": "public",
  "username": "postgres",
  "password": "testpass",
  "ssl": false
}
EOF

docker run --rm -v /tmp/postgres-config.json:/secrets/config.json \
  airbyte/destination-postgres:3.1.0 check --config /secrets/config.json
```

A successful run ends with:
```json
{"type":"CONNECTION_STATUS","connectionStatus":{"status":"SUCCEEDED"}}
```

This exercises the connector's full write path (create schema/table/index, `COPY FROM STDIN`
bulk insert, count, drop) — not just a ping — so a `SUCCEEDED` result is meaningful. It does
**not** exercise `column_encryption` (the check operation always runs against a synthetic
throwaway stream with no catalog, so the feature can't be wired up there — see
`PostgresWriter.validateColumnEncryption()`'s KDoc). To smoke-test encryption itself, run a real
`write` sync against a stream configured with `column_encryption`, then inspect the resulting
column in Postgres directly — it should contain base64 text, not the original value.

On the remote host, run the same command against `airbyte/destination-postgres:<version>` (the
image you just deployed) instead of building it fresh, to confirm the *deployed* artifact works.

## 5. Wiring it into Airbyte

This locally-modified image is not published to Docker Hub — it only exists wherever you've
built/deployed it. To use it in a running Airbyte (OSS) instance, register a custom destination
definition pointing at `airbyte/destination-postgres` with the deployed tag (e.g. `3.1.0`) as the
Docker image/tag, instead of the public `airbyte/destination-postgres` image from Docker Hub. How
exactly to do this depends on which Airbyte OSS deployment mode (`abctl`, docker-compose, Helm)
you're running — check that deployment's docs for "add a custom connector" / "override connector
image" before wiring this in for real syncs.

## 6. Column-level encryption (`column_encryption`)

Config shape (see `PostgresSpecification.kt` for the full JSON Schema):

```json
{
  "column_encryption": {
    "mode": "enabled",
    "encryption_key": "<base64, 32 bytes / 256 bits — e.g. output of `openssl rand -base64 32`>",
    "encrypted_columns": [
      { "namespace": "public", "stream": "customers", "column": "ssn" },
      { "stream": "customers", "column": "email" }
    ]
  }
}
```

- Encryption is AES-256-GCM with a random nonce per value, base64-encoded, stored as opaque
  `varchar` text — this connector never decrypts on read.
- `namespace` is optional per rule; when omitted, the rule matches that stream name in any
  namespace.
- `column` must be the **final** (post-mapping) destination column name.
- An encrypted column **cannot** be a primary key or cursor column for a Dedupe stream — the
  random nonce means upsert matching would never see two encryptions of the same value as equal.
  This is validated (and the sync fails fast) in `PostgresWriter.setup()`.
- There is no key rotation: changing `encryption_key` makes previously-synced encrypted values
  undecryptable with the new key.

## 7. Rollback

The locally-built image (tagged `:dev` as well as the version) and any previously-deployed
version tag on the remote host are kept side by side (loading a new tag doesn't delete old ones).
To roll back, point whatever runs syncs (Airbyte connector definition, or manual `docker run`
commands) back at the older tag — no re-deployment needed if it's still present on the host. If
it isn't, rebuild it from the corresponding commit and repeat §2-§3.

## 8. Known gaps before treating column encryption as production-ready

- **Verified so far:** unit tests for `AesGcmCipher`, `ColumnEncryptionResolver`, and
  `PostgresColumnEncryptor` (round-trip, per-encryption-random-nonce, namespace/stream matching,
  null-passthrough), plus the full pre-existing `destination-postgres` unit test suite (100
  tests) and a Docker image build, all passing. `PostgresWriter.setup()`'s config-vs-catalog
  validation (unknown columns; PK/cursor conflicts) is implemented but only unit-testable
  indirectly (validation short-circuits when encryption is disabled, matching the pre-existing
  test suite's mocks).
- **Not yet exercised end-to-end against a real Postgres instance with `column_encryption`
  enabled** (the pre-existing `integrationTestJava` suite requires a working Testcontainers
  Docker environment, which failed in this environment with "Previous attempts to find a Docker
  environment failed" — a pre-existing environment limitation, not something introduced by this
  change; see the raw failure in `build/reports/tests/integrationTestJava/`). Before relying on
  this in production, run a real `write` sync against a stream with `column_encryption`
  configured and confirm the encrypted column decrypts correctly with `AesGcmCipher.decrypt()`
  (or an equivalent AES-256-GCM implementation) using the configured key.
- Encrypted-column values are stored as unconstrained `varchar` in the final table — if the
  stream's schema evolves (column added/removed) the usual `ALTER TABLE` schema-evolution path
  applies; it has not been specifically tested against a column transitioning into/out of
  `encrypted_columns` between syncs.
