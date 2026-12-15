# airbyte-integrations

Custom Airbyte connectors and the k3s deployment, kept in one repo independent of
the upstream Airbyte source tree.

```
connectors/
  destination-mysql/         MySQL destination v2 (bulk CDK, direct-load, column encryption)
  destination-postgres/      upstream Postgres destination + column encryption (AES-GCM)
  destination-outbound-api/  pushes records/status to external HTTP APIs, delivery tracking DB
deployment/
  k3s/                       Helm/k3s/k3d deployment of Airbyte (Makefile, values, production/)
  scripts/                   host ops: TLS-trust fixes, new-environment setup, PG checks
tools/
  sync-to-airbyte.sh         copy connectors into an Airbyte checkout (+ build/deploy)
  pull-from-airbyte.sh       copy connectors edited in the Airbyte checkout back here
```

## Building connectors

The connectors are built by Airbyte's Gradle build (bulk CDK, docker convention
plugins), so an Airbyte source checkout is used as a build workspace. This repo is
the source of truth; the checkout is overwritten on every sync.

```bash
git clone https://github.com/airbytehq/airbyte.git ../airbyte   # once
tools/sync-to-airbyte.sh destination-mysql                       # copy only
tools/sync-to-airbyte.sh --build destination-mysql               # copy + build image (linux/amd64)
tools/sync-to-airbyte.sh --deploy cmcdatagw destination-mysql    # copy + build + ship over SSH
```

Set `AIRBYTE_REPO=/path/to/airbyte` if the checkout is not at `../airbyte`.
Each connector's own `DEPLOYMENT.md` / `scripts/` describe build and deploy details.

If you changed files directly inside the Airbyte checkout, bring them back with
`tools/pull-from-airbyte.sh <connector>` before committing.

## Deploying Airbyte

See [deployment/k3s/README.md](deployment/k3s/README.md):

```bash
cd deployment/k3s
make local          # k3d on macOS/Linux, bundled Postgres
make production     # real k3s on a Linux host, external Postgres (.env from .env.example)
```

`.env`, kubeconfigs and rendered values are git-ignored; copy `.env.example` and fill in
real values on each host.
