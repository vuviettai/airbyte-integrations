# destination-mysql — Build & Deployment Guide

This connector was rewritten from Airbyte's old JDBC/typing-deduping CDK onto the new **Bulk Load
CDK** (Direct Load architecture), and adds an optional **column-level AES-256-GCM encryption**
feature that does not exist in any other Airbyte connector. This document covers how to build,
verify, and deploy the resulting Docker image to our infrastructure.

## 1. Prerequisites

- Docker Desktop (or a Docker daemon) running locally.
- This repo checked out at `/Users/vuviettai/Workspace/reseach/airbyte/airbyte` (a full Airbyte
  OSS monorepo checkout — the Gradle build depends on shared plugins and CDK modules that only
  exist inside this monorepo; the connector cannot currently be built standalone outside of it).
- SSH access to the deployment target, configured as the `cmcdatagw` host alias in
  `~/.ssh/config` (already set up: `root@192.168.12.30:2211`). The remote host must have Docker
  installed and the SSH user must be able to run `docker load`.
- Java/Gradle toolchain: none needed manually — `./gradlew` (the wrapper committed in the repo)
  downloads everything required.

## 2. Build the image

```bash
cd airbyte-integrations/connectors/destination-mysql
./scripts/build-image.sh [version]
```

- `[version]` is optional; it defaults to the `dockerImageTag` currently set in `metadata.yaml`
  (at time of writing: `2.0.0`).
- Under the hood this runs `./gradlew :airbyte-integrations:connectors:destination-mysql:build`
  (compiles Kotlin, runs SpotBugs, builds the Docker image via the repo's
  `airbyte-connector-docker-convention` plugin), then tags the resulting
  `airbyte/destination-mysql:dev` image as `airbyte/destination-mysql:<version>`.
- Expect this to take a few minutes on a clean Gradle cache; it's fast (a few seconds) on
  subsequent runs since Gradle/Docker layers are cached.

**Verify the image exists locally:**
```bash
docker images airbyte/destination-mysql
```

## 3. Deploy the image to cmcdatagw

```bash
./scripts/deploy-image.sh [version] [ssh_host_alias]
```

- Both arguments are optional; defaults are the `metadata.yaml` version and `cmcdatagw`.
- This does **not** use a Docker registry. It streams the image directly over SSH:
  `docker save <image> | gzip | ssh <host> 'gunzip | docker load'`. This is simplest for a
  single deployment target with no registry infrastructure, at the cost of a slow transfer for a
  ~1.1GB image over a constrained link (observed: several minutes). If we ever deploy to more
  than one host regularly, switch to pushing to a registry instead (see §6).
- The script verifies SSH connectivity first, and prints `docker images` output from the remote
  host at the end so you can confirm the image landed.

## 4. Verify the deployed image works

Before trusting a deployment, run the connector's `check` operation against a real MySQL
instance reachable from wherever the image will actually run. Locally, this looks like:

```bash
# Start a throwaway MySQL 8 for testing
docker run -d --name mysql-smoketest -e MYSQL_ROOT_PASSWORD=testpass \
  -e MYSQL_DATABASE=testdb -p 3307:3306 mysql:8.0

# config.json (adjust host/port/credentials for your real target)
cat > /tmp/mysql-config.json <<'EOF'
{
  "host": "host.docker.internal",
  "port": 3307,
  "database": "testdb",
  "username": "root",
  "password": "testpass",
  "ssl_mode": {"mode": "disabled"}
}
EOF

docker run --rm -v /tmp/mysql-config.json:/secrets/config.json \
  airbyte/destination-mysql:2.0.0 check --config /secrets/config.json
```

A successful run ends with:
```json
{"type":"CONNECTION_STATUS","connectionStatus":{"status":"SUCCEEDED"}}
```

This exercises the connector's full write path (create namespace/table/index, `LOAD DATA LOCAL
INFILE` bulk insert, count, drop) — not just a ping — so a `SUCCEEDED` result is meaningful.

On the remote host, run the same command against `airbyte/destination-mysql:<version>` (the
image you just deployed) instead of building it fresh, to confirm the *deployed* artifact works,
not just your local build.

## 5. Wiring it into Airbyte

This image is not published to Docker Hub — it only exists locally and on `cmcdatagw`. To use it
in a running Airbyte (OSS) instance:

- **Self-Managed connector definition**: in the Airbyte UI/API, register a custom destination
  definition pointing at `airbyte/destination-mysql` with the deployed tag (e.g. `2.0.0`) as the
  Docker image/tag, instead of the public `airbyte/destination-mysql` image from Docker Hub. How
  exactly to do this depends on which Airbyte OSS version/deployment mode (`abctl`,
  docker-compose, Helm) is running on `cmcdatagw` — check that deployment's docs for "add a
  custom connector" / "override connector image" before wiring this in for real syncs.
- **Ad-hoc / manual syncs**: you can also just run `docker run ... airbyte/destination-mysql:2.0.0
  write --config ... --catalog ...` directly against a piped stream of `AirbyteMessage` records,
  without going through the Airbyte platform at all (this is what §4 does for `check`).

## 6. If we outgrow the SSH-transfer approach

The `docker save | ssh | docker load` approach in `deploy-image.sh` is fine for one host. If more
hosts need this image regularly, switch to a registry-based flow instead:
```bash
docker tag airbyte/destination-mysql:2.0.0 <registry>/airbyte/destination-mysql:2.0.0
docker push <registry>/airbyte/destination-mysql:2.0.0
# on each target host:
docker pull <registry>/airbyte/destination-mysql:2.0.0
```
This isn't set up yet since we only have one deployment target today.

## 7. Rollback

Both the locally-built image (tagged `:dev` as well as the version) and any previously-deployed
version tag on `cmcdatagw` are kept side by side (loading a new tag doesn't delete old ones). To
roll back:
```bash
ssh cmcdatagw docker images airbyte/destination-mysql   # find the previous good tag
# then point whatever runs syncs (Airbyte connector definition, or your manual docker run
# commands) back at that older tag - no re-deployment needed if it's still present locally on
# cmcdatagw.
```
If the older version isn't present anymore, rebuild it: `git checkout <old commit/tag> --
airbyte-integrations/connectors/destination-mysql`, then repeat §2-§3.

## 8. Known gaps before treating this as production-ready

- **No automated test suite yet.** The connector's own old-CDK test suite (unit + integration +
  testFixtures) was incompatible with the new CDK and was removed; nothing has replaced it yet.
  All verification so far is the manual `check` smoke test in §4, run successfully against a real
  MySQL 8 container (which surfaced and fixed one real bug: missing
  `allowPublicKeyRetrieval=true` for MySQL 8's default `caching_sha2_password` auth over
  non-SSL connections).
- **Dedupe/upsert path (`ON ... JOIN` temp-table merge) and the column-encryption feature have
  only been code-reviewed, not exercised end-to-end with real data yet** (only `append`-mode
  `check` has been run against real MySQL). Before relying on this for `append_dedup` syncs or
  encrypted columns in production, run a real `write` operation covering: incremental append,
  append+dedupe (including a second sync that updates existing rows), full-refresh overwrite, and
  (if used) column encryption with a PK/cursor-collision negative test.
- **`destination-mysql-strict-encrypt`** (the old separate Cloud/forced-SSL connector) is
  untouched; `metadata.yaml`'s `registryOverrides.cloud` still points at it rather than at this
  unified connector's own OSS/Cloud spec variants. Don't flip that until the above gaps are
  closed and this connector has been validated on Cloud.
- **MySQL `ALTER TABLE ... MODIFY COLUMN`** (schema evolution) has no transactional rollback in
  MySQL — a failure partway through a multi-column change can leave the table in a partially
  altered state. This is a known, documented limitation (see `MySQLDirectLoadSqlGenerator.kt`),
  not something this deployment process can mitigate; it's a reason to test schema-evolving
  syncs carefully before relying on them.

## 9. Changelog of locally deployed versions

The image on cmcdatagw is the 2.0.0 image with only the connector jar replaced. Build directory:
`/root/build-destination-mysql-<ver>/` (Dockerfile + connector.jar). Import into the abctl kind node with
`docker save airbyte/destination-mysql:<ver> | docker exec -i airbyte-abctl-control-plane ctr -n k8s.io images import -`,
then set the custom definition MySQLV2 (b45d6a74) to the new tag.

- **2.0.1** (2026-11-10): string columns narrowed by hand (e.g. TEXT -> VARCHAR(64)) are no longer
  MODIFYed back; idx_pk/idx_cursor are recreated only when they exist.
- **2.0.2** (2026-11-26): every NEW table gets `<prefix>_seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY`
  (insertion order; readers can walk `seq > ? order by seq limit n` on the PK).
  - It is excluded from schema diffing (never dropped) and from the LOAD DATA / copy / upsert column lists.
  - A table rebuilt by refresh/overwrite continues at MAX(seq)+1 of the old table.
  - Flushes into one table are serialized, so seq order equals commit order under innodb_autoinc_lock_mode=2.
  - An UPDATE (dedupe merge) keeps a row's seq.
  - Existing tables are NOT altered automatically.
  - Unit tests: MySQLSeqColumnTest. E2E against MySQL 8.0 covered append x2, overwrite refresh and append_dedup.
