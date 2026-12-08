# 7. Deployment: one Oracle Always Free VM with Docker Compose

Date: 2026-12-08

## Status

Accepted.

| Item | Date |
|---|---|
| Decided | 2026-12-08 |
| Re-check prices | 2027-06-08 |

## Context

Phase 2 must be deployed at a public URL by the end of week 7 (NFR-11, roadmap S9). The system has three
runtime parts: the Quarkus 3.40 JVM app (about 300 MB, ADR 0001), PostgreSQL (pgvector from week 14, L-2)
and Keycloak as OIDC provider (ADR 0008). Requirements that limit the host:

- NFR-1: hosting, data storage, CI and backups on free tiers, $0/month.
- NFR-5: best effort, no SLA; the first request after idle gets a complete response within 30 s.
- NFR-6: automatic daily backup, each kept 7 days; one restore tested before week 7.
- NFR-7: the public URL serves content only over HTTPS.
- ADR 0008: Keycloak must fit NFR-1 and NFR-5, otherwise ADR 0008 is revisited (roadmap S7).

Keycloak sets the memory floor. Its container guide says to give it "at least 750 MB" to approach the old
512 MB heap and recommends 2 GB for small production deployments; heap defaults are 70% max / 50% initial
of the container limit ([Keycloak containers](https://www.keycloak.org/server/containers)).

Options compared on 2026-12-08 (prices in USD unless marked EUR, without VAT; all sources accessed
2026-12-08):

| Option | Free tier | Cheapest paid | Fit |
|---|---|---|---|
| Fly.io | $5 usage/month with a card; max 3 Machines; above $5 the **whole month** is billed ([free plan](https://docs.fly.io/about/free-plan.md)) | 512 MB Machine $3.69, 1 GB $6.70 ([pricing](https://docs.fly.io/about/pricing)); Managed Postgres $4, pauses after 15 min, wakes in 15-25 s ([developer plan](https://docs.fly.io/postgres/developer-plan.md)) | App + Keycloak + Postgres ≈ $11.38/month (own calculation) |
| Render | 512 MB / 0.1 CPU, sleeps after 15 min, about 1 min to wake, 750 h/month per workspace; free Postgres expires after 30 days ([free](https://render.com/docs/free)) | Web $7, Postgres $6 + $0.30/GB ([pricing](https://render.com/pricing)) | Cold start risks NFR-5; free DB expiry breaks NFR-6 |
| Railway | $5 usage/month, 0.5 GB RAM per service, one 0.5 GB volume ([free plan](https://docs.railway.com/pricing/free-plan)) | Hobby $5 incl. $5 usage; RAM $10/GB-month ([plans](https://docs.railway.com/pricing/plans)) | Keycloak does not fit 0.5 GB; full stack ≈ $12.65-14.65/month (own calculation) |
| Koyeb | New users need a paid plan ([announcement](https://www.koyeb.com/blog/koyeb-is-joining-mistral-ai-to-build-the-future-of-ai-infrastructure)) | Pro $29/month + compute ([pricing](https://www.koyeb.com/pricing)) | Over budget |
| Hetzner CX23 | none | 2 vCPU / 4 GB / 40 GB, €5.99 net incl. IPv4; marked "not available" ([Hetzner](https://www.hetzner.com/cloud/cost-optimized/)) | Not $0 (NFR-1) |
| Oracle Always Free A1 | 1,500 OCPU-h + 9,000 GB-h/month = 2 OCPU / 12 GB Arm; 200 GB block storage; 10 TB/month egress; idle VMs may be reclaimed ([Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm)) | Pay-As-You-Go above the free allowance ([FAQ](https://www.oracle.com/cloud/free/faq/)) | $0, always on, enough RAM |
| Neon / Supabase (DB only) | Neon: 1 GB, 100 CU-h, scale to zero after 5 min ([plans](https://neon.com/docs/introduction/plans)); Supabase: 500 MB, paused after 7 days of low activity ([pricing](https://supabase.com/pricing)) | Neon Launch, no minimum; Supabase Pro $25 | Wake-up and quotas add risk to NFR-5 |
| Cloud-IAM (Keycloak only) | 1 realm, 100 users, no custom domain, no SLA, no backup ([pricing](https://www.cloud-iam.com/pricing)) | Starter €225/month | No backup (NFR-6); realm settings for S5 unverified |

The owner also wants to learn running a VPS: Linux, Docker Compose, a reverse proxy, backups and restores.

## Decision

Run the whole system on **one Oracle Cloud Always Free Ampere A1 VM** (arm64, up to 2 OCPU / 12 GB) with
Docker Compose:

- `caddy`: the only container with public ports (80, 443). Automatic HTTPS
  ([Caddy](https://caddyserver.com/docs/automatic-https)); HTTP is redirected to HTTPS (NFR-7). Routes the app
  host to Quarkus and the auth host to Keycloak; Keycloak only gets `/realms/`, `/resources/` and
  `/.well-known/`; `/admin/`, `/realms/master/` and management port 9000 are not proxied
  ([reverse proxy](https://www.keycloak.org/server/reverseproxy)).
- `app`: the Quarkus JVM image from `ghcr.io`, pinned by tag (git SHA), with a memory limit.
- `keycloak`: `quay.io/keycloak/keycloak`, pinned version, `start --optimized`, `KC_DB=postgres`,
  `KC_HOSTNAME=https://<auth-host>`, `KC_PROXY_HEADERS=xforwarded`, `KC_HTTP_ENABLED=true`,
  `KC_HEALTH_ENABLED=true`, memory limit of at least 750 MB, sized towards the recommended 2 GB
  ([containers](https://www.keycloak.org/server/containers), [hostname](https://www.keycloak.org/server/hostname)).
- `postgres`: `pgvector/pgvector:pg17` (publishes `linux/arm64`,
  [tag](https://hub.docker.com/v2/repositories/pgvector/pgvector/tags/pg17)), one server with two databases and
  roles: `learninghub` and `keycloak` ([Keycloak DB](https://www.keycloak.org/server/db)). No public port.
- Deploy: CI builds and pushes the image to `ghcr.io` with `GITHUB_TOKEN`
  ([publishing](https://docs.github.com/en/actions/tutorials/publish-packages/publish-docker-images)); the S9
  deploy job connects over SSH and runs `docker compose pull && docker compose up -d`
  ([GHCR](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry)).
  No Watchtower: deploys are explicit and pinned.

Check against the requirements and ADR 0008:

| Requirement | How this decision meets it |
|---|---|
| NFR-1 $0/month | Always Free A1, block storage and egress; GHCR storage and bandwidth "currently free" ([GitHub Packages](https://docs.github.com/en/billing/concepts/product-billing/github-packages)); Actions free for public repos ([GitHub Actions](https://docs.github.com/en/billing/concepts/product-billing/github-actions)) |
| NFR-5 first request ≤ 30 s | Containers run all the time; there is no scale to zero, so no cold start |
| NFR-6 daily backup, 7 days, restore test | Nightly dump job (Consequences); restore test is part of S7 |
| NFR-7 HTTPS only | Caddy terminates TLS and redirects HTTP; no other public port |
| ADR 0008 | Self-hosted Keycloak fits NFR-1 and NFR-5, so ADR 0008 stands; realm settings stay under our control for S5 and S6 |

## Consequences

**Monthly cost**

- €0/month while usage stays inside the Always Free allowance. Signup needs card verification
  ([Free Tier](https://www.oracle.com/cloud/free/)). Do not upgrade to Pay-As-You-Go without a new decision:
  it allows charges above the allowance ([FAQ](https://www.oracle.com/cloud/free/faq/)).
- HTTPS needs a DNS name for the app and the auth host. A paid domain would break NFR-1, so a free
  hostname or an already owned domain is chosen in S9.

**Limits we accept**

- **Idle reclamation:** Oracle may reclaim an Always Free VM when CPU (95th percentile), network and memory
  are all below 20% over 7 days
  ([Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm)).
  The docs name no Pay-As-You-Go exemption. Our idea that the running JVMs keep memory above the threshold
  must be checked with monitoring after deployment. Mitigation: the backups below and a rebuild runbook, so
  a reclaimed VM can be recreated from Git, GHCR and the latest dump.
- **Account inactivity:** accounts idle for 30 days may be suspended or terminated
  ([FAQ](https://www.oracle.com/cloud/free/faq/)). The owner signs in to the console at least monthly.
- **Capacity:** A1 can fail with "out of host capacity", and Always Free compute must be in the home region.
- **arm64 only:** every image must publish `linux/arm64`. pgvector does. The CI job builds the app image for
  `linux/arm64` (and `linux/amd64` for local use) with Buildx
  ([multi-platform](https://docs.docker.com/build/building/multi-platform/)). Keycloak and Caddy arm64 images
  are checked in S7 before provisioning.
- **Single point of failure:** app, Keycloak and database share one VM. NFR-5 is best effort with no SLA,
  so this is accepted.
- **We run operations ourselves:** OS and container patching, disk space, log size, certificate renewal
  (automatic in Caddy) and monitoring. This is the learning goal, and also the main cost in time.
- **Documentation conflicts:** older pages give A1 as 4 OCPU / 24 GB; we plan with the current 2 / 12.
  Re-check on the date in Status.

**Where secrets live**

- On the VM: one `.env` file (mode 600, owned by the deploy user, never in Git) or Compose `secrets:` files
  under `/run/secrets` ([env](https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/),
  [secrets](https://docs.docker.com/compose/how-tos/use-secrets/)). These are plain files on disk, not an
  encrypted store. They hold `QUARKUS_OIDC_AUTH_SERVER_URL`, `QUARKUS_OIDC_CREDENTIALS_SECRET` (ADR 0008),
  database passwords and the Keycloak bootstrap admin.
- In GitHub Actions secrets: the SSH deploy key and the VM host key
  ([Actions secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)),
  and, if the GHCR package is private, a `read:packages` token for the VM.
- Nothing secret in images, the repository or logs (NFR-8, AGENTS.md).

**Daily backup (NFR-6)**

- A nightly job on the VM runs `pg_dump -Fc` for both databases, `learninghub` and `keycloak`, so app data
  and Keycloak users and realm settings are covered. The job deletes dumps older than 7 days.
- The dumps are copied off the VM every day, so a reclaimed or broken VM does not take the backups with it.
  The free target is chosen and verified against NFR-1 in S7. Always Free also includes five block volume
  backups
  ([Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm)),
  but five slots are fewer than seven daily copies, so they are not the NFR-6 backup.
- S7 restores one dump into a fresh database and checks row counts (`pg_restore --list` is the S7 check).
- A failed backup job must be visible, for example as a failed scheduled GitHub Actions check, not only a
  log line on the VM.

**How to roll back**

- App: set the image tag in `.env` to the previous git SHA and run `docker compose up -d app`. Images stay
  in GHCR, so this needs no rebuild.
- Flyway migrations are forward only (ADR 0003). An older image runs only if the newer schema is still
  compatible with it. If not, restore the dump taken before the deploy. The deploy job therefore takes a dump
  before it runs a new image that contains migrations.
- Keycloak: pinned version. A Keycloak upgrade migrates its database, so the deploy job takes a dump of
  `keycloak` first; rollback is old image plus that dump.
- VM lost or reclaimed: create a new A1 VM, install Docker, copy `.env`, `docker compose up -d`, restore the
  latest dumps, and point DNS to the new IP. This runbook is written in S7 and tried once.

**MCP server (week 9, L-1)**

- The MCP module runs inside the same Quarkus app (architecture section 6), so there is no new container
  and no new host. Caddy forwards the MCP path on the app host unchanged; it is HTTPS like the rest (NFR-7).
- MCP clients send Keycloak bearer tokens (ADR 0008). They may need their own Keycloak client; that is
  realm configuration, not hosting.
- Memory: measure the app container after L-1 and raise its limit if needed. 12 GB leaves room.

**pgvector (weeks 14-15, L-2, L-3)**

- The database image is already `pgvector/pgvector:pg17`, so week 14 needs no image change, only a
  Flyway migration with `CREATE EXTENSION vector;` in the `learninghub` database
  ([pgvector](https://github.com/pgvector/pgvector#docker)). Dev Services and tests should use the same
  image and major version so that migrations are tested against the production setup.
- Embedding and LLM calls must also fit NFR-1. Running a model on this VM would compete with Keycloak and
  PostgreSQL for 2 OCPUs and 12 GB, so that choice needs its own ADR.
- Backups grow with the embeddings table. Check dump size and duration against the backup target in week 14.

**Follow-up documents**

- `docs/architecture.md` (hosting is "not decided yet", future ADR 0007) and `docs/roadmap.md` S7 and S9
  are updated to this decision.
- Re-check Oracle's Always Free terms and the prices in the Context table on 2027-06-08. If Oracle
  removes or changes the allowance, compare the options again in a new ADR.
