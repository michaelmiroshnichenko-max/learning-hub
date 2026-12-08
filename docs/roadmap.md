# Learning Hub — Roadmap (phase 2, weeks 4-7)

Status: Draft v0.4 · Date: 2026-12-08 · Sources: docs/requirements.md, docs/architecture.md, docs/adr/ (0001-0008)

## Rules

- One stage = one agent session = one PR into `main`. CI must be green before merge (NFR-11).
- Each stage is a vertical slice: Flyway migration + module code + Qute/HTMX view + tests for its FRs.
  Exception: S1-S4a deliver the JSON API under `/api` (ADR 0006); the note HTML views (new-note form with
  data-policy notice, show, edit, list) follow in S4H.
  Tables and columns are created in the stage that first needs them, not up front (ADR 0003).
- Every test for an FR carries a JUnit tag with the FR id, e.g. `@Tag("FR-3")`, so a stage can be
  verified on its own. CI always runs the full suite.
- Commands are for CI and Linux/macOS. On Windows use `.\mvnw.cmd` with `JAVA_HOME` set to JDK 25.
- A stage starts only when its open questions (see "Decisions before a stage") are answered.
- Stages that touch FR-1, FR-2, FR-9, cookies or tokens get a human review before merge (ADR 0004, ADR 0008).
- Record AI credits used per stage in the PR description (NFR-2).
- Until S3a, tests use `@TestSecurity` and dev mode uses a dev-profile-only learner seeded from a
  separate Flyway location (architecture §2). Nothing is publicly deployed before S9.
- S3 "Users and roles" is split into one-session stages S3a-S3d. Source links and note delete, planned
  as S3 before, are now S4a.

## Stages

| Stage | Goal | FR ids | Week | Verify command | Done when |
|-------|------|--------|------|----------------|-----------|
| S0 | Skeleton: Quarkus 3.40 on Java 25, `shared` module (base layout, HTMX 2.0.11 served from `/static`, `htmx.config.responseHandling` for 400/404/422), JSON logging, health check, ArchUnit module rules, `AGENTS.md`, GitHub Actions CI, Dockerfile | — (NFR-5, NFR-9, NFR-11; ADR 0001-0002) | 4 | `./mvnw verify` | CI green on the PR; `/q/health/ready` returns UP in a `@QuarkusTest`; ArchUnit runs in CI; `docker build` succeeds in CI; `AGENTS.md` lists build/test commands, module rules, FR test tags, migration rules (naming, never edit a merged migration), no secrets in the repo, no `plan` folder in commits |
| S1 | Create and view a note via the JSON API (ADR 0005, 0006): PostgreSQL via Dev Services, Flyway (`db/migration`, `migrate-at-start`, `validate` in CI), persistence extensions, minimal `account` table (`id`, `login`, `created_at`), dev/test learner seed, `note` table, `POST /api/notes`, `GET /api/notes/{id}` with safe Markdown rendering (`bodyHtml`), problem-details mappers in `shared` | FR-3, FR-5 (view), FR-9 | 5 | `./mvnw verify` | Items S1.1-S1.12 in "S1 and S2 in detail" |
| S2 | Tags, edit and paged list via the JSON API: `tag`, `note_tag` tables, tags by name in `POST`/`PUT /api/notes`, `GET /api/tags`, `DELETE /api/tags/{id}`, `GET /api/notes` with `page`, `size` and `tag` (ADR 0006) | FR-4, FR-5 (edit), FR-6 (paging), FR-7 (tags), FR-9 | 5 | `./mvnw verify` | Items S2.1-S2.10 in "S1 and S2 in detail" |
| S3a | OIDC with Keycloak (pending ADR 0008): `quarkus-oidc`, Keycloak Dev Services with a committed dev/test realm file (realm roles `user` (ADR 0008), `admin`; users for learner A, learner B, an admin-only user and a user with both roles; no real passwords), `quarkus.oidc.auth-server-url` only from env outside dev/test, `GET /api/me` | FR-1 | 6 | `./mvnw verify -Dgroups=FR-1` | ADR 0008 accepted (supersedes ADR 0004); every `/api` endpoint except `/api/info` returns 401 without a token, with a malformed, wrongly signed or expired token (FR-1); `GET /api/me` returns `{sub, username, roles}` for a real Dev Services token obtained with `KeycloakTestClient`; no client secret or user password outside the dev/test realm file and `%dev`/`%test` config; human review done |
| S3b | Owner from the token: map the token subject to `account.id` in `shared` (`CurrentUser`), Flyway migration for the mapping, remove the `learninghub.dev.current-user-id` fallback, move dev data owned by `dev-user` (`…000d`) and test learners to realm users (option per "Decisions before a stage") | FR-1, FR-9 | 6 | `./mvnw verify -Dgroups=FR-1,FR-9` | New `V<n>__…` migration only, no merged migration edited; a note created with a learner token is owned by that learner's `account.id`; an unknown subject gets 401, not a new owner; `CurrentUser` has no dev fallback and no config key can bypass sign-in; dev mode signs in as alice and sees her 150 seeded notes; all S1/S2 tests pass with real or `@TestSecurity` identities; human review done |
| S3c | Roles and ownership checks with access tests: `@RolesAllowed("user")` on note and tag resources, `@RolesAllowed("admin")` on `/api/admin/**`, new `admin` module with `GET /api/admin/stats` over count-only `account.api` and `note.api` (new `account.enabled` column, `V5`), ArchUnit rules updated (`admin -> account`, `admin -> note`), `ownerId` in note body rejected | FR-2, FR-9, FR-10 | 6 | `./mvnw verify -Dgroups=FR-2,FR-9,FR-10` | Admin-only user gets 403 on every note and tag endpoint; `user`-only user gets 403 on `/api/admin/stats`; user with both roles sees only own notes and tags; another user's note id (GET, PUT, DELETE) and tag id (DELETE, `tag` filter) behave as unknown: same 404 body or empty page; `ownerId` in `POST`/`PUT` gives 422 with `field` = `ownerId` and nothing changes, also when it equals the caller's id (done); stats return only `accounts`, `enabledAccounts`, `notes`, `tags` totals (OQ-22 applied) (done); ArchUnit passes with the new rules; human review done |
| S3d | Learning status (Practice 4): `V6` adds `note.status`, `PATCH /api/notes/{id}/status`, `status` filter on `GET /api/notes`, `GET /api/progress` summary | FR-11, FR-9 | 6 | `./mvnw verify -Dgroups=FR-11,FR-9` | OQ-23 answered as FR-11 (done). Every criterion of that FR has a tagged test; status is stored per owner and never visible to other users or Admins (FR-9); invalid values give 422 and change nothing |
| S4a | Source links (moved from S2, then from S3) and delete own notes: `source_link` table, links in `POST`/`PUT` and view, `DELETE /api/notes/{id}` | FR-4, FR-5, FR-9 | 6 | `./mvnw verify -Dgroups=FR-4,FR-5,FR-9` | `http`/`https` links saved in order, other schemes or invalid URLs give 422 with `field` = `sourceLinks[i]`, links never fetched; delete removes the note, its links, its tag links and orphan tags; delete of another user's note returns 404; learner role required (S3c); OQ-12 behaviour tested |
| S4 | `GET /api/notes`: text search and week filter on top of the S2 list (ADR 0006) | FR-6, FR-7, FR-9 | 5 | `./mvnw verify` | `week` outside 1-26 gives 422; text match on title and body ignores case, per OQ-1; week filter; combined criteria (text, tags, week); no match gives `items: []` and `totalItems: 0`; other users' notes never appear |
| S4H | Note HTML views (ADR 0002) over the S1-S4a services: list with search, filters and pager; new-note and edit forms with data-policy notice; show page with rendered Markdown; delete; problem details rendered as HTML fragments. Pages share the origin of `/api` behind Caddy (ADR 0007): HTMX and all assets come from `/static`, with no CDN, no other origin and no CORS; links, form actions and redirects are relative, so they work behind the proxy. Until S5, pages are reached with bearer tokens in tests (`TestUser`); browser sign-in arrives with the S5 code flow. As built: browser sign-in with the OIDC code flow (`hybrid` tenant, client `learning-hub-web`, `/auth/callback`; `/api` stays bearer-only in its own tenant, ADR 0008 amendment); htmx 2.0.11 from the `org.mvnpm:htmx.org` jar at `/_static/htmx.org/2.0.11/`; status change on the show page (FR-11); ordered after S4 and S4a, and their parts (`q`, week, links, delete) are added to the pages with them | FR-1, FR-3, FR-5, FR-6, FR-7, FR-9, FR-11 · NFR-7, NFR-9 | 6 | `./mvnw verify -Dgroups=FR-1,FR-3,FR-5,FR-6,FR-7,FR-9,FR-11` | Each page returns 200 for own data and 404 for another user's note; both forms show the data-policy notice (FR-9); a 422 renders the field message into the form's error target; an empty list shows "no notes found" (FR-6); rendered body is inert as in S1.9; no rendered page references an absolute `http:` URL or another origin in `script`, `link`, `img` or `form` (tested); `quarkus.http.cors` stays disabled; page requests log no note content (NFR-9) |
| S4T | Tests: coverage gaps (own PR, tests and test tooling only, no feature code): `quarkus-jacoco` coverage report in CI; ArchUnit module rules from architecture §2 (planned in S0, not in the repo yet); log test for NFR-8 and NFR-9 (sample note content, passwords and tokens absent from captured logs); a traceability list mapping each acceptance criterion of FR-1..FR-7 and FR-9..FR-11 to a tagged test, with missing tests added; NFR-12 test: the `prod` profile's Flyway locations are only `db/migration` | FR-1..FR-7, FR-9..FR-11 · NFR-8, NFR-9, NFR-12 | 7 | `./mvnw verify` | Coverage report (`target/jacoco-report`) uploaded as a CI artifact; uncovered branches in `note`, `shared` and `admin` either get a test or are listed with a reason in the PR; ArchUnit passes on `main` and is shown failing on a deliberate forbidden dependency (in the PR, not merged); log test passes; every FR criterion in the traceability list names a test; no change under `src/main/java`; a bug found here gets a failing test here and its fix in a separate PR |
| S5 | Keycloak hardening for sign-in and sign-out (ADR 0008): realm settings as code (realm file or `kcadm` script in the repo): brute-force detection 5 failures / 15 min, SSO Session Idle 8 h, password policy per OQ-2, Argon2 hashing; the browser code flow exists since S4H, so S5 adds `HttpOnly`/`Secure`/`SameSite` cookie hardening, a CSRF token, expired-session handling for htmx requests and sign-out (logout link) for the browser; sign-out ends the Keycloak session; key rotation procedure written down | FR-1, FR-9 | 6 | `./mvnw verify -Dgroups=FR-1,FR-9` | Valid credentials start a session; wrong credentials give one generic message; 5 failures lock for 15 min, also for valid credentials (tested against Dev Services Keycloak); signed-out, expired or idle (8 h) sessions are rejected; every page except sign-in, health and `/api/info` requires a session; realm settings in the repo match the deployed realm; no password, token or client secret in logs (NFR-8); human review done |
| S6 | Admin account management in Keycloak: create, disable, reset password through the Keycloak admin console (or admin REST API), first Admin bootstrap from env, `account` row linked on first sign-in (S3b); runbook in `docs/` | FR-2, FR-9 | 6 | `./mvnw verify -Dgroups=FR-2,FR-9` | Admin creates an account with roles; duplicate login rejected with a reason; disable and reset end all sessions of that user at once (tested: old token rejected); non-Admin gets 403 on every admin function; Admin sees no notes, tags, links or progress; runbook covers create, disable, reset, key rotation; human review done |
| S7 | Hosting and backups per ADR 0007: provision one Oracle Cloud Always Free Ampere A1 VM (arm64, home region, Free Tier account, no Pay-As-You-Go upgrade) with Docker and Compose; `deploy/compose.yaml` and `deploy/Caddyfile` in the repo with `caddy`, `keycloak` (pinned version, `start --optimized`, memory limit ≥ 750 MB) and `postgres` (`pgvector/pgvector:pg17`, databases and roles `learninghub` and `keycloak`, no public port); production realm created without dev/test users; nightly `pg_dump -Fc` of both databases, kept 7 days on the VM and copied daily to a free off-VM target; failed backup visible in GitHub Actions; restore test; VM rebuild runbook in `docs/` | — (NFR-1, NFR-5, NFR-6, NFR-12) | 6 | `pg_restore --list <latest-off-VM-dump>` | ADR 0007 accepted (done); `docker buildx imagetools inspect` lists `linux/arm64` for every pinned image (Keycloak, Caddy, pgvector); only `caddy` publishes ports (`docker compose ps`); secrets only in `.env` (mode 600) on the VM; production realm has no alice, bob, carol or dave (NFR-12); a dump of each database is created automatically every day, copied off the VM, and dumps older than 7 days are deleted; one dump of each database restored into a fresh database and row counts checked before week 7 ends (NFR-6); runbook tried once on a fresh VM (app container added in S9); cost $0 (NFR-1) |
| S8 | Progress by course week: `course_start` and `week_progress` tables, week statuses, note counts via `note.api`, overall %, current-week highlight | FR-8, FR-9 | 7 | `./mvnw verify -Dgroups=FR-8,FR-9` | Invalid start date rejected and the old one kept; 26 week ranges derived; all weeks "not started" by default; invalid week or status changes nothing; overall % = done weeks / 26; current week highlighted only when a start date is set, in the OQ-5 time zone; counts include only own notes |
| S9 | Deploy the app per ADR 0007: Dockerfile for the Quarkus JVM app (planned in S0, not in the repo yet); CI builds `linux/arm64` and `linux/amd64` with Buildx and pushes to `ghcr.io` tagged by git SHA with `GITHUB_TOKEN`, from `main` only; deploy job over SSH (deploy key and pinned VM host key in Actions secrets) sets the tag in `.env`, takes a dump before an image with new migrations, runs `docker compose pull && docker compose up -d`, then the smoke test; `app` behind Caddy with forwarded headers trusted; $0 DNS names for the app and auth hosts; Keycloak `/admin/`, `/realms/master/` and port 9000 not proxied; first Admin created from env | — (NFR-1, NFR-5, NFR-7, NFR-11, NFR-12) | 7 | `deploy/smoke-test.sh https://<app-host> https://<auth-host>` | `docker buildx imagetools inspect ghcr.io/<owner>/learning-hub:<sha>` lists both platforms; deploy job green on `main`; smoke test checks: `/q/health/ready` UP over HTTPS, `http://` on both hosts redirects to `https://` (NFR-7), `/.well-known/openid-configuration` of realm `learning-hub` has an `https` issuer, `/admin/` on the auth host is not reachable, `/api/notes` without a token gives 401; first request after idle answers correctly within 30 s (NFR-5); `flyway_schema_history` has no `R__dev_seed` or `R__dev_learners` row (NFR-12); rollback to the previous SHA tried once; OIDC client secret, Keycloak admin and DB credentials only in `.env` on the VM and in Actions secrets; cost $0 |
| S10 | Phase 2 acceptance: Maven profile `e2e` with Playwright browser tests and its own CI job; NFR-4 load check with NFR-3 seed data; cost and agent-share report | FR-1, FR-3, FR-6, FR-8 (end-to-end) · NFR-2, NFR-3, NFR-4, NFR-11 | 7 | `./mvnw verify -Pe2e` | `e2e` profile defined in `pom.xml`; CI installs browsers and the job fails when a browser test fails; tests pass for sign-in, create note with a visible validation error, search, set week status; search p95 ≤ 1 s and sign-in, create, edit, list and progress p95 ≤ 2 s (profile per OQ-20); AI credits per week and total recorded; agent code share measured per OQ-8 and > 90% |

## S1 and S2 in detail

Each item is one check in the PR. Test classes are in `src/test/java/dev/learninghub/<module>/` and carry
the FR tag. On Windows replace `./mvnw` with `.\mvnw.cmd` (JDK 25).

### S1 — Create and view a note (JSON API)

| # | Done when | Verify |
|---|-----------|--------|
| S1.1 | Approved extensions added (`hibernate-orm-panache`, `jdbc-postgresql`, `flyway`, `hibernate-validator`, Markdown renderer and HTML sanitiser); `schema-management.strategy=validate`; app starts on Dev Services PostgreSQL | `./mvnw verify` |
| S1.2 | Migrations create minimal `account` (`id uuid`, `login`, `created_at`) and `note` with `note_seq`, `CHECK (course_week BETWEEN 1 AND 26)` and index `(owner_id, updated_at DESC, id DESC)`, as in architecture §4; Hibernate `validate` passes | `./mvnw test -Dtest=NoteCreateTest` |
| S1.3 | Dev/test seed (two learners with fixed UUIDs) lives in a separate Flyway location, enabled only with `%dev` and `%test` | `./mvnw test -Dtest=SeedLocationTest` |
| S1.4 | `POST /api/notes` with valid data returns 201, `Location: /api/notes/{id}`, owner = current user, `createdAt` = `updatedAt` | `./mvnw test -Dtest=NoteCreateTest -Dgroups=FR-3` |
| S1.5 | Missing or empty `title` or `body` returns 422 with `errors[].field` naming the field (OQ-17) | `./mvnw test -Dtest=NoteCreateTest -Dgroups=FR-3` |
| S1.6 | Body over 100 KB returns 422 stating the limit; `title` longer than the OQ-11 limit returns 422 | `./mvnw test -Dtest=NoteCreateTest -Dgroups=FR-3` |
| S1.7 | `courseWeek` outside 1-26, a fraction (`2.5`) or a string returns 422 with `field` = `courseWeek` stating the range; a missing week is accepted; malformed JSON returns 400 | `./mvnw test -Dtest=NoteCreateTest -Dgroups=FR-3` |
| S1.8 | `GET /api/notes/{id}` returns 200 with title, body, `bodyHtml`, course week, created and updated times | `./mvnw test -Dtest=NoteViewTest -Dgroups=FR-5` |
| S1.9 | `<script>`, raw HTML and `javascript:` links in the body are inert in `bodyHtml` | `./mvnw test -Dtest=MarkdownRendererTest -Dgroups=FR-5` |
| S1.10 | Another user's note id and an unknown id return the same 404 problem body | `./mvnw test -Dtest=NotePrivacyTest -Dgroups=FR-9` |
| S1.11 | Errors are `application/problem+json` as in architecture §5; malformed JSON gives 400; no stack trace or submitted value in any error body | `./mvnw test -Dtest=ProblemDetailsTest` |
| S1.12 | Stage check: the full suite is green | `./mvnw verify` |

### S2 — Tags, edit and paged list (JSON API)

Source links moved to S3 (now S4a) so that S2 can deliver the tag filter and paging the list needs.

| # | Done when | Verify |
|---|-----------|--------|
| S2.1 | `V3__create_tag.sql` creates `tag` (`varchar(50)`, OQ-11) with `tag_seq`, `UNIQUE (owner_id, name)`, `note_tag` with primary key `(note_id, tag_id)`, index `(tag_id, note_id)`, cascades as in architecture §4; Hibernate `validate` passes | `./mvnw test -Dtest=NoteTagsTest` |
| S2.2 | Tag names in `POST /api/notes` are trimmed and lowercased; `Java`, `java`, ` JAVA ` give one tag | `./mvnw test -Dtest=NoteTagsTest -Dgroups=FR-4` |
| S2.3 | 11 distinct tags return 422 stating the limit; 10 distinct tags plus case duplicates are accepted; a blank tag or one over 50 characters returns 422 with `field` = `tags[i]` | `./mvnw test -Dtest=NoteTagsTest -Dgroups=FR-4` |
| S2.4 | An existing tag of the owner is reused; unknown names are created for the owner; two parallel creates of the same new tag both succeed with one `tag` row | `./mvnw test -Dtest=NoteTagsTest -Dgroups=FR-4` |
| S2.5 | `PUT /api/notes/{id}` applies FR-3 and FR-4 rules, replaces the tags and updates `updatedAt`; another user's note returns 404 | `./mvnw test -Dtest=NoteUpdateTest,NoteTagsTest -Dgroups=FR-5` |
| S2.6 | `GET /api/notes/{id}` returns `tags` sorted by name | `./mvnw test -Dtest=NoteTagsTest -Dgroups=FR-4` |
| S2.7 | `GET /api/tags` returns `[{id, name}]` sorted by name, only the current user's tags; users A and B with the same tag name get separate rows | `./mvnw test -Dtest=TagPrivacyTest,TagResourceTest` |
| S2.8 | `DELETE /api/tags/{id}` returns 204, unlinks the tag, keeps the notes and their `updatedAt`; another user's tag id returns 404 | `./mvnw test -Dtest=TagResourceTest -Dgroups=FR-4,FR-9` |
| S2.9 | `GET /api/notes`: `updatedAt desc, id desc`, 20 per page, page from 0, envelope with `totalItems` and `totalPages`; equal `updatedAt` never repeats or vanishes across pages; `size` outside 1-100 or negative `page` gives 422; repeated `tag` requires all tags; unknown tag gives an empty page; one page costs at most 3 SQL statements | `./mvnw test -Dtest=NoteListTest,NoteTagFilterTest,NoteListQueryCountTest` |
| S2.10 | Stage check: the full suite is green, including S1 | `./mvnw verify` |

## Decisions before a stage

| Stage | Open questions to answer first | Why |
|-------|-------------------------------|-----|
| S1 | OQ-7, OQ-11, OQ-17; minimal part of OQ-16 | Supported browsers/language; title and link limits; "empty" and 100 KB rules; S1 creates `account.login` as `text not null unique` (case-sensitive); if OQ-16 needs other rules, S3a or S3b changes it with a new migration |
| S3a | ADR 0008 (OIDC with Keycloak) written and accepted; OQ-16 (login identifier) | ADR 0004 is Proposed and chose own JWT; Keycloak must fit NFR-1 and NFR-5 (checked in S7); login identifier shown by `/api/me` |
| S3b | Answered in ADR 0008, "Subject mapping": (1) new column `account.subject text NOT NULL UNIQUE` holds the token `sub`; `account.id` and `owner_id` stay uuids; `CurrentUser` looks up the account by subject; unknown subject gives 401, no auto-create; the `learninghub.dev.current-user-id` fallback is removed. (2) `dev-user` data is deleted and reseeded, no data migration: `V4` only adds `account.subject` and passes on an empty database and on one with dev seed data; dev seed owners become alice and bob (`subject` = realm id), `dev-user` and `other-user` are removed; test seed accounts map to the realm users the tests use | Migration content and dev data |
| S3c | OQ-22 | Whether small totals may be shown in `/api/admin/stats` |
| S3d | OQ-23 (answered: FR-11) | Meaning, values and owner of "learning status" (Practice 4) |
| S4a | OQ-12 | Concurrent edits and save after delete |
| S4 | OQ-1 | Search matching rule and whether an index is needed |
| S5 | OQ-2, OQ-15, OQ-21 | Password policy, activity definition, lockout counter, mapped to Keycloak realm settings |
| S6 | OQ-4, OQ-10, OQ-14 | Last-Admin protection, early unlock, re-enable |
| S7 | OQ-18; free off-VM backup target (NFR-1); Oracle home region with A1 capacity | Whether a restore may bring back deleted notes; ADR 0007 leaves the backup target to S7; Always Free compute exists only in the home region |
| S8 | OQ-5, OQ-6 | Time zone for the current week; fixed 26 weeks |
| S9 | $0 DNS names for the app and auth hosts; GHCR package public or private | HTTPS needs host names and a paid domain breaks NFR-1; a private package needs a `read:packages` token on the VM |
| S10 | OQ-8, OQ-19, OQ-20 | Agent-share metric; capacity limits; load-test profile |

## FR coverage

| FR | Module | Stages |
|----|--------|--------|
| FR-1 Sign in and sign out | `auth`, `shared` (`/api/me`) | S3a, S3b, S4H (browser sign-in), S5, S10 |
| FR-2 Manage user accounts | `account` | S3c (role checks), S6 |
| FR-3 Create a note | `note` | S1, S4H, S10 |
| FR-4 Tags and source links | `note` | S2 (tags), S4a (source links) |
| FR-5 View, edit, delete | `note` | S1, S2 (edit), S4a, S4H |
| FR-6 Search by text | `note` | S2 (list, paging), S4, S4H, S10 |
| FR-7 Filter by tags and week | `note` | S2 (tags), S4, S4H |
| FR-8 Progress by course week | `progress` | S8, S10 |
| FR-9 Note privacy | all | S1-S8, S3b (owner from token), S3c (roles, foreign ids, `ownerId`), S4H (every slice adds its own privacy tests; S4H shows the data-policy notice) |
| FR-10 System statistics for Admin | `admin` | S3c |
| FR-11 Learning status of notes | `note` | S3d, S4H |

## Risks to the schedule

- Week 6 now carries S3a-S3d, S4a, S4H, S5, S6 and S7. S7 cannot move later, because NFR-6 needs a
  restore before week 7. If week 6 overruns, S3d and S4H move to the start of week 7,
  before S8.
- S4H (note HTML views) must be merged before S10, whose browser tests use it.
- S4H's browser sign-in test depends on the test port 8081 in the `learning-hub-web` redirect URIs; a port
  change breaks it.
- If S6 slips, it moves to week 7 before S9; S9 must not deploy without S3a-S3c, S5, S6 and S4T merged.
- The NFR-4 load check is not reduced to search only. If it fails or cannot finish, the gap is written
  into the week-7 report and agreed explicitly; the requirement is not dropped silently.
- All production services run on one Oracle Always Free VM (ADR 0007). If A1 capacity is not available
  in the home region at S7, or the VM is reclaimed or the account suspended, S7 and S9 slip. Off-VM
  backups and the rebuild runbook limit data loss. No free host with the same memory was found, so moving
  needs a new ADR. Re-check prices and Always Free terms on 2027-06-08.

## Later (phases 3-6, not in this roadmap)

| Item | Requirement | Week | Fits into (docs/architecture.md §6) |
|------|-------------|------|-------------------------------------|
| MCP server: Copilot sessions read and add notes; import of learning-log.md | L-1 | 9 | New `mcp` module over `note.api`, bearer JWT |
| Semantic search | L-2 | 14-15 | New `embedding` module, pgvector, `note_chunk` table |
| Ask my notes (RAG) | L-3 | 14-15 | New `ask` module over `embedding` and `note.api` |
| Quiz generation and answer evals | L-4 | 16-17 | New `quiz` module; needs FRs first |
| Personal agent | L-5 | 22-23 | External client via `mcp` |
| Export own notes as Markdown | L-6 | open | `GET /notes/export` in `note` |
| Admin delete account, audit trail, self-service password reset | OQ-3, OQ-9, OQ-13 | open | Not needed for phase 2; new FRs first, then new stages |
