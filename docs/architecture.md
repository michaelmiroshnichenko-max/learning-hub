# Learning Hub — Architecture

Status: Draft v0.4 · Date: 2026-12-08 · Sources: docs/requirements.md, docs/adr/0001-0008
Scope: phase 2 (FR-1 to FR-10). Every element below cites the FR or NFR it exists for.

> Identity uses OIDC with Keycloak (ADR 0008, accepted; supersedes ADR 0004). The app verifies Keycloak
> bearer tokens and maps the token subject to `account.id` through `account.subject` (S3b). The session
> model in sections 3.2 and 4 (own JWT, `auth_session`, sign-in columns on `account`) still describes the
> superseded ADR 0004 and is replaced by Keycloak realm settings in S5 and S6.

## 1. Context and containers

```mermaid
flowchart LR
    learner([Learner]) -- "HTTPS (NFR-7)" --> hub
    admin([Admin]) -- "HTTPS (NFR-7)" --> hub
    hub[Learning Hub]
    gha[GitHub Actions] -- "build, test, deploy (NFR-11)" --> hub
```

```mermaid
flowchart LR
    browser["Browser<br/>Qute HTML + HTMX 2 (ADR 0002)"]
    app["Quarkus 3.40 app, Java 25<br/>Docker container (ADR 0001)"]
    db[("PostgreSQL<br/>schema by Flyway 13 (ADR 0003)")]
    backup[("Daily backups, kept 7 days (NFR-6)")]
    browser -- "HTML pages and fragments, auth cookie" --> app
    app -- "JDBC" --> db
    db -- "daily dump" --> backup
```

| Container | Purpose | Requirements |
|-----------|---------|--------------|
| Browser | Renders server HTML; HTMX swaps fragments. No build step. HTMX pinned to 2.0.11 and served by the app from `/static`, no CDN. | FR-1..FR-9, ADR 0002 |
| Quarkus app | All business rules, auth, Markdown rendering, HTML templates. Single deployable. | FR-1..FR-9, NFR-5 |
| PostgreSQL | Only data store. Every user-data row has an owner. | FR-3..FR-9, NFR-3 |
| Backups | Automatic daily dump, 7-day retention, restore tested before week 7. | NFR-6 |

### 1.1 Deployment (ADR 0007)

Hosting is decided in ADR 0007: one Oracle Cloud Always Free Ampere A1 VM (arm64, 2 OCPU / 12 GB) runs
all containers with Docker Compose. GitHub Actions builds the image, GHCR stores it, and a deploy job
over SSH runs it (S9). Backups leave the VM every day (S7).

```mermaid
flowchart LR
    client(["Browser, MCP client"])
    subgraph github["GitHub"]
        gha["GitHub Actions<br/>verify, image build, deploy job"]
        ghcr[("GHCR<br/>app image linux/arm64 + linux/amd64,<br/>tagged by git SHA")]
    end
    subgraph vm["Oracle Always Free A1 VM (arm64) · Docker Compose"]
        caddy["caddy<br/>only public ports 80, 443<br/>TLS, HTTP to HTTPS redirect"]
        app["app<br/>Quarkus JVM, memory limit"]
        kc["keycloak<br/>pinned version, ≥ 750 MB"]
        pg[("postgres<br/>pgvector/pgvector:pg17<br/>DBs learninghub, keycloak")]
        dump["nightly pg_dump -Fc<br/>both DBs, kept 7 days"]
    end
    backup[("Off-VM backup target<br/>free, chosen in S7")]
    client -- "HTTPS app host" --> caddy
    client -- "HTTPS auth host" --> caddy
    caddy -- "app host" --> app
    caddy -- "auth host: /realms/, /resources/, /.well-known/ only" --> kc
    app -- "JDBC" --> pg
    kc -- "JDBC" --> pg
    app -. "OIDC metadata, signing keys" .-> kc
    pg --> dump
    dump -- "daily copy" --> backup
    gha -- "push image (GITHUB_TOKEN)" --> ghcr
    gha -- "SSH: docker compose pull, up -d" --> vm
    ghcr -- "pull pinned tag" --> app
```

| Element | Purpose | Requirements |
|---------|---------|--------------|
| A1 VM | Always on, so there is no cold start. One host is a single point of failure, accepted because there is no SLA. Idle reclamation and account inactivity are accepted risks (ADR 0007). | NFR-1, NFR-5 |
| caddy | Terminates TLS with automatic certificates and redirects HTTP. Keycloak `/admin/`, `/realms/master/` and management port 9000 are not proxied. | NFR-7 |
| app | Image pinned by git SHA. Rollback means setting the previous tag. Gets forwarded headers from Caddy. | NFR-5, NFR-11 |
| keycloak | Self-hosted OIDC provider (ADR 0008). The production realm is created without dev/test users. | FR-1, FR-2, NFR-12 |
| postgres | One server with two databases and roles, and no public port. The pgvector image is already in place for L-2. | FR-3..FR-11, L-2 |
| Backups | Nightly dumps of `learninghub` and `keycloak`, 7 days on the VM, copied off the VM daily. A failed job is visible in GitHub Actions. One restore is tested in S7. | NFR-6 |
| GitHub Actions, GHCR | CI, multi-arch image build and SSH deploy. Free for public repos; GHCR storage "currently free". | NFR-1, NFR-11 |

Secrets live only in `.env` on the VM (mode 600, or Compose `secrets:` files) and in GitHub Actions
secrets (SSH deploy key, VM host key). Never in images, the repository or logs (NFR-8).

## 2. Modules

Package by feature. Each module owns its tables, templates and endpoints.
A module exposes only its `api` sub-package; everything else is internal.

| Module | Responsibility | FRs | Owns tables |
|--------|----------------|-----|-------------|
| `shared` | Problem details, validation mapping, current-user lookup (account id, login, roles), `GET /api/me`, base layout template | cross-cutting, FR-1 | — |
| `account` | Accounts, roles, Admin create / disable / reset password, first Admin bootstrap | FR-2 | `account`, `account_role` |
| `auth` | Sign-in, sign-out, lockout, sessions, inactivity timeout, JWT cookie | FR-1 | `auth_session` |
| `note` | Notes, tags, source links, Markdown rendering, search and filters, learning status and its summary, ownership checks | FR-3, FR-4, FR-5, FR-6, FR-7, FR-9, FR-11 | `note`, `tag`, `note_tag`, `source_link` |
| `progress` | Course start date, week statuses, notes per week, overall progress | FR-8, FR-9 | `course_start`, `week_progress` |
| `admin` | System statistics for Admins: reads totals through `account.api` and `note.api` only | FR-10, FR-9 | — |

Allowed dependencies (enforced by an ArchUnit test in CI):

```mermaid
flowchart TD
    auth --> account
    progress --> note
    admin --> account
    admin --> note
    auth --> shared
    account --> shared
    note --> shared
    progress --> shared
    admin --> shared
```

- A module may call only another module's `api` package. No access to another module's entities or tables.
- No cycles. `account` never calls `auth`: disable and reset set `account.sessions_valid_after`,
  and `auth` checks it on every request (FR-2).
- `progress` reads note counts per week through `note.api` (FR-8). It never queries `note` tables.
  It keeps the course start date in its own `course_start` table, so it needs no access to `account`.
- `admin` reads only totals over all users through `account.api` and `note.api` (FR-10). These `api`
  methods return counts, never rows, and take no owner id, so they cannot be used to read one user's data.
  No other module may call them (FR-9).
- `note` and `progress` get the current user's id from `shared` (current-user lookup), not from
  `account` or `auth`. Their `owner_id` columns are foreign keys to `account.id` at database level only.
- Current-user lookup (ADR 0008, from S3b): `CurrentUser` (`@RequestScoped`) reads the subject from the
  token (`JsonWebToken.getSubject()`), finds the `account` row with that `subject` once per request and returns
  its `account.id`. A missing or unknown subject gives 401; no account is created on first sign-in, and there is
  no dev fallback. No other code reads the token or principal to find the owner.
- `shared` depends on no feature module.
- Schema order: the `account` table is created first with only `id`, `login`, `created_at`, because
  `owner_id` needs it. Sign-in columns and the other `account` and `auth` tables are added later by new
  migrations (ADR 0003); `subject` is added in S3b (ADR 0008), `enabled` in S3c
  (FR-10 totals; disabling itself happens in Keycloak, S6). Dev and test profiles seed learner
  accounts from a separate Flyway location that is never enabled in production; from S3b these accounts
  belong to realm users (`subject` = their fixed realm id).

## 3. API

Two kinds of endpoints call the same `note` services and apply the same rules:
- JSON API under `/api` (ADR 0006), built first in S1-S4. Tests use it now and MCP clients later (L-1).
- Server-rendered HTML pages (ADR 0002), added later. Forms and HTMX send form data; responses are
  full pages or HTML fragments.

Every endpoint except sign-in and health requires a valid access token from S3a on (FR-1). From S3a, tests
sign in with real Keycloak Dev Services tokens (`KeycloakTestClient`). From S3b the token subject is mapped
to `account.id` through `account.subject` (section 2); until then the subject is used as the account id.
Role `user` endpoints always filter by the current user's id (FR-9).

### 3.1 JSON API (ADR 0006)

Role: `user` (ADR 0008), `admin`, or "signed-in" (any role). Without a valid token every endpoint returns 401;
with a valid token but without the role it returns 403 (FR-1, FR-2, FR-9). Roles are enforced from S3c.

| Method | Path | Role | Success | Errors | Purpose | FR | Stage |
|--------|------|------|---------|--------|---------|----|-------|
| GET | `/api/me` | signed-in | 200 `{sub, username, roles}` | 401 | Current user's token subject, login and roles from the token; nothing about other accounts | FR-1 | S3a |
| GET | `/api/notes?page=0&size=20&tag=&week=&status=` | user | 200 page envelope | 401, 403, 422 invalid `page`, `size`, `week` or `status` | List own notes, sorted `updatedAt desc, id desc`; repeated `tag` means all tags required; `week` 1-26; `status` `NEW`, `LEARNING` or `LEARNED`; text query `q` (OQ-1); all given criteria must match; no match gives `items: []`, `totalItems: 0` | FR-6, FR-7, FR-9, FR-11 | S2 (paging, `tag`), S3d (`status`, done), S4 (`q`, `week`) |
| POST | `/api/notes` | user | 201 + `Location`, note | 400 malformed JSON, 401, 403, 422 validation or `ownerId` in body | Create note with tags, source links, course week; owner = current user | FR-3, FR-4, FR-9 | S1, S2, S4a (links), S3c (`ownerId`, done) |
| GET | `/api/notes/{id}` | user | 200 note | 401, 403, 404 | Show own note with `bodyHtml` (rendered and sanitised) | FR-5, FR-9 | S1 |
| PUT | `/api/notes/{id}` | user | 200 note | 400, 401, 403, 404, 422 (incl. `ownerId` in body) | Replace title, body, week, tags, links; set `updatedAt` | FR-3, FR-4, FR-5, FR-9 | S2, S4a (links), S3c (`ownerId`, done) |
| DELETE | `/api/notes/{id}` | user | 204 | 401, 403, 404 | Delete permanently with links, tag links and orphan tags | FR-5, FR-9 | S4a |
| PATCH | `/api/notes/{id}/status` | user | 200 note | 400, 401, 403, 404, 422 `status` missing or not `NEW`, `LEARNING`, `LEARNED` | Set own note's learning status; every change allowed, same status changes nothing; `updatedAt` unchanged | FR-11, FR-9 | S3d (done) |
| GET | `/api/progress?tag=` | user | 200 `{tag, counts: {NEW, LEARNING, LEARNED}, total, learnedPercent}` | 401, 403 | Own notes per learning status, `learnedPercent` rounded down (0 without notes); `tag` limits to own notes with that tag; unknown or another user's tag gives all zeros | FR-11, FR-9 | S3d (done) |
| GET | `/api/tags` | user | 200 array of `{id, name}` | 401, 403 | Own tags, sorted by name | FR-4, FR-9 | S2 |
| DELETE | `/api/tags/{id}` | user | 204 | 401, 403, 404 | Delete own tag and unlink it from notes (ADR 0005) | FR-4, FR-9 | S2 |
| GET | `/api/admin/stats` | admin | 200 `{accounts, enabledAccounts, notes, tags}` | 401, 403 | Totals over all users; no per-user values, titles, bodies or tag names (OQ-22) | FR-10, FR-9 | S3c (done) |
| GET | `/api/info` | anonymous | 200 `{name, version, commit}` | — | Application name, version and deployed commit (`APP_COMMIT`, default `dev`) | — | S0 |

`ownerId` in a note request body gives 422 with `field` = `ownerId`, even when it equals the current
user's id (FR-9). The request records have no owner field; the resource rejects such a body instead of
ignoring it.
Progress by course week (FR-8) has HTML endpoints only in phase 2 (section 3.2); if it needs JSON later it goes
under `/api/progress/weeks`. `GET /api/progress` is the learning-status summary (FR-11), served by `note`.
The transition rule lives only in `Note.changeStatus` (FR-11: every change is allowed).

Note request (`POST`, `PUT`) and response; ids are numbers, times are ISO-8601 UTC (ADR 0005):

```json
{
  "id": 42,
  "title": "Panache paging",
  "body": "Use `Page.of(index, size)` ...",
  "bodyHtml": "<p>Use <code>Page.of(index, size)</code> ...</p>",
  "courseWeek": 5,
  "tags": ["java", "quarkus"],
  "status": "LEARNING",
  "sourceLinks": ["https://quarkus.io/version/3.40/guides/hibernate-orm-panache"],
  "createdAt": "2026-11-26T15:00:00.123456Z",
  "updatedAt": "2026-11-26T15:00:00.123456Z"
}
```

- Requests send `title`, `body`, `courseWeek`, `tags`, `sourceLinks`; `id`, `bodyHtml`, `status` and times are
  response-only (`status` is set with `PATCH /api/notes/{id}/status`). Request and response bodies are records;
  entities never cross the API boundary.
- List page: `{"items": [...], "page": 0, "size": 20, "totalItems": 57, "totalPages": 3}`. Items are
  summaries (`id`, `title`, `courseWeek`, `tags`, `status`, `updatedAt`) without the body. Tags for a page are
  loaded in one query, not per row. A page costs three statements: the projected page query with
  `LIMIT/OFFSET`, its count, and the tags of the page's notes. Collections are never fetch-joined in a
  paged query. Tag names are sorted by code point, not by database collation.

### 3.2 HTML pages (ADR 0002; note pages in S4H, others in S5, S6, S8)

With OIDC and Keycloak (ADR 0008, roadmap S3a and S5), `/login`, the sign-in form, lockout and the
`/admin/accounts` actions move to Keycloak; the rows below then only redirect or link to it.

| Method | Path | Role | Purpose | FR |
|--------|------|------|---------|----|
| GET | `/login` | anonymous | Sign-in form | FR-1 |
| POST | `/login` | anonymous | Check credentials, lockout, start session | FR-1 |
| POST | `/logout` | any signed-in | End current session | FR-1 |
| GET | `/admin/accounts` | admin | List accounts (no note data) | FR-2, FR-9 |
| POST | `/admin/accounts` | admin | Create account with initial password and roles | FR-2 |
| POST | `/admin/accounts/{id}/disable` | admin | Disable account, end its sessions | FR-2 |
| POST | `/admin/accounts/{id}/password` | admin | Set new initial password, end sessions | FR-2 |
| GET | `/` | any signed-in | Redirect to `/notes` (role `user`) or `/admin/accounts` | FR-1 |
| GET | `/notes?q=&tag=&week=&page=` | user | List, search and filter own notes, 20 per page | FR-6, FR-7, FR-9 |
| GET | `/notes/new` | user | New-note form with data-policy notice | FR-3, FR-9 |
| POST | `/notes` | user | Create note with tags, links, week | FR-3, FR-4 |
| GET | `/notes/{id}` | user | Show note with rendered Markdown | FR-5, FR-9 |
| GET | `/notes/{id}/edit` | user | Edit form with data-policy notice | FR-5, FR-9 |
| PUT | `/notes/{id}` | user | Save changes (FR-3 and FR-4 rules apply) | FR-5, FR-4 |
| DELETE | `/notes/{id}` | user | Delete permanently | FR-5 |
| GET | `/progress` | user | 26 weeks: dates, note counts, status, highlight, overall % | FR-8 |
| PUT | `/progress/start-date` | user | Set course start date | FR-8 |
| PUT | `/progress/weeks/{week}` | user | Set week status | FR-8 |
| GET | `/q/health/ready` | anonymous | Readiness for deploy and warm-up checks | NFR-5, NFR-11 |

Rules:
- As built in S4H (note pages, `note/NotePageResource`, `@RolesAllowed("user")`): browser sign-in is the OIDC
  code flow (ADR 0008 amendment), so `/login` and `/logout` are Keycloak pages. Forms post with plain HTML
  methods: `POST /notes/{id}` saves an edit and `POST /notes/{id}/status` changes the learning status (FR-11);
  without htmx they answer 303 (POST-redirect-GET), with htmx 204 + `HX-Redirect` or the status fragment.
  Invalid input re-renders the form with 422 (whole page, or only the fields for htmx). An htmx request
  (`HX-Request`, but not `HX-History-Restore-Request`) gets a fragment, and such responses set
  `Vary: HX-Request`. `q`, `week`, links and delete follow with S4 and S4a.
- A note or tag id that is unknown or owned by another user returns the same 404, in JSON and HTML (FR-9).
- `PUT` and `DELETE` are sent by HTMX (`hx-put`, `hx-delete`) (FR-5, FR-8).
- Authentication (ADR 0004, superseded by ADR 0008; kept until S5 rewrites it): Quarkus security with SmallRye JWT;
  passwords hashed with bcrypt (NFR-8); the JWT is kept in an `HttpOnly`, `Secure`, `SameSite=Strict`
  cookie, so scripts cannot read it and other sites cannot trigger state changes (FR-1, FR-9).
  Role checks use `@RolesAllowed("user")` and `@RolesAllowed("admin")` on every resource;
  `/login`, `/q/health/ready` and `/api/info` are the only `@PermitAll` endpoints. The signing key comes from an
  environment variable (section 5). Under ADR 0008 (accepted) Keycloak signs the tokens and the
  app only verifies them; the Keycloak realm roles are `user` and `admin` (ADR 0008).

## 4. Data model

IDs, times, strings and tag rules follow ADR 0005. `title varchar(200)` (S1) and tag `name varchar(50)` (S2)
are decided (OQ-11); other
`varchar` lengths below are proposals until OQ-11 is fully answered; the final values are set in the migration
that creates the column.

```mermaid
erDiagram
    ACCOUNT ||--o{ ACCOUNT_ROLE : has
    ACCOUNT ||--o{ AUTH_SESSION : has
    ACCOUNT ||--o{ NOTE : owns
    ACCOUNT ||--o{ TAG : owns
    ACCOUNT ||--o{ WEEK_PROGRESS : owns
    ACCOUNT ||--o| COURSE_START : has
    NOTE ||--o{ NOTE_TAG : has
    TAG ||--o{ NOTE_TAG : labels
    NOTE ||--o{ SOURCE_LINK : has

    ACCOUNT {
        uuid id PK "S1"
        text login UK "S1, not null, OQ-16"
        timestamptz created_at "S1, not null, default now()"
        text subject UK "S3b, not null, token sub, ADR 0008"
        text password_hash "S5, bcrypt, NFR-8"
        boolean enabled "S3c, not null, default true"
        int failed_attempts "S5, not null, default 0"
        timestamptz locked_until "S5, nullable"
        timestamptz sessions_valid_after "S5, not null"
    }
    ACCOUNT_ROLE {
        uuid account_id PK, FK "not null"
        text role PK "CHECK user or admin"
    }
    AUTH_SESSION {
        uuid id PK "JWT sid claim"
        uuid account_id FK "not null"
        timestamptz created_at "not null"
        timestamptz last_activity_at "not null"
        timestamptz ended_at "nullable"
    }
    NOTE {
        bigint id PK "note_seq, INCREMENT BY 50"
        uuid owner_id FK "not null"
        varchar(200) title "not null, OQ-11"
        text body "not null, max 100 KB checked in code, OQ-17"
        smallint course_week "nullable, CHECK 1-26"
        timestamptz created_at "not null"
        timestamptz updated_at "not null"
        varchar(10) status "S3d, not null, default NEW, CHECK NEW LEARNING LEARNED"
    }
    TAG {
        bigint id PK "tag_seq, INCREMENT BY 50"
        uuid owner_id FK "not null"
        varchar(50) name "not null, lowercase, UNIQUE (owner_id, name)"
    }
    NOTE_TAG {
        bigint note_id PK, FK "ON DELETE CASCADE"
        bigint tag_id PK, FK "ON DELETE CASCADE"
    }
    SOURCE_LINK {
        bigint id PK "source_link_seq, INCREMENT BY 50"
        bigint note_id FK "not null, ON DELETE CASCADE"
        varchar(2048) url "not null, http or https"
        smallint position "not null, UNIQUE (note_id, position)"
    }
    WEEK_PROGRESS {
        uuid owner_id PK, FK "not null"
        smallint week PK "CHECK 1-26"
        text status "CHECK in_progress or done"
    }
    COURSE_START {
        uuid owner_id PK, FK "account.id"
        date start_date "not null, FR-8"
    }
```

Constraints and indexes beyond primary keys:

| Table | Constraint or index | Why |
|-------|---------------------|-----|
| `account` | `UNIQUE (subject)`; also serves the current-user lookup by subject | FR-1, FR-9, ADR 0008 |
| `note` | `CHECK (course_week BETWEEN 1 AND 26)` | FR-3 |
| `note` | `CHECK (status IN ('NEW', 'LEARNING', 'LEARNED'))`, `NOT NULL DEFAULT 'NEW'` (V6) | FR-11 |
| `note` | index `(owner_id, updated_at DESC, id DESC)` | Owner filter and default sort (FR-6, FR-9, NFR-4) |
| `tag` | `UNIQUE (owner_id, name)`; also serves lookups by name | FR-4, FR-9 |
| `note_tag` | primary key `(note_id, tag_id)`; index `(tag_id, note_id)` | Tags of a page; cascade from `tag`, tag filter as index-only scan (FR-7) |
| `source_link` | `UNIQUE (note_id, position)`; also serves lookups by note | FR-4 |
| `week_progress` | primary key `(owner_id, week)`, `CHECK (week BETWEEN 1 AND 26)`, `CHECK (status IN ('in_progress', 'done'))` | FR-8 |
| all `owner_id`, `account_id` | `FOREIGN KEY ... REFERENCES account(id)`, no cascade | Account delete is out of scope (OQ-3) |
| sequences | `note_seq`, `tag_seq`, `source_link_seq` with `INCREMENT BY 50` | Hibernate default allocation (ADR 0005) |

- Ownership: `note`, `tag`, `week_progress` and `course_start` carry `owner_id`; every query filters by it (FR-9).
  `note_tag` and `source_link` are reached only through an owned note or tag.
  Tags are per owner, so tag names never leak between users.
- Constraints in the database as well as in code: `course_week` and `week` between 1 and 26,
  `status` check, unique `(owner_id, name)` on `tag`, primary key `(owner_id, week)` on `week_progress`
  (FR-3, FR-4, FR-8). `varchar` lengths match `@Size` on the request records (ADR 0005).
- No `week_progress` row means "not started" (FR-8). No `course_start` row means no start date, so no
  week is highlighted. Week dates are derived from `course_start.start_date`, not stored.
- Note delete is a hard delete with `ON DELETE CASCADE` to `note_tag` and `source_link` (FR-5).
  Orphan tags are removed in the same transaction.
- Tag delete removes its `note_tag` rows; the notes stay and their `updated_at` does not change (ADR 0005).
- Text search starts as a case-insensitive match on title and body; a `pg_trgm` or full-text index is
  added if OQ-1 or the NFR-4 measurement requires it.
- Session validity (FR-1, FR-2): a request is accepted only if the JWT signature and `exp` are valid,
  the `auth_session` row is not ended, `last_activity_at` is within 8 hours, the account is enabled, and
  the session was created after `sessions_valid_after`. This refines the revocation check in ADR 0004.
- Token lifetime (ADR 0004): the JWT is short-lived (default 15 min, config value) and carries the
  `auth_session` id as `sid`. When a request passes all checks above and the token is older than half
  its lifetime, the app issues a new token in the same cookie. Ending the session therefore stops
  renewal at once, and the 8-hour inactivity rule depends only on `last_activity_at` (OQ-15).
- Migrations (ADR 0003): SQL files in `src/main/resources/db/migration`, named
  `V<n>__<description>.sql`, applied with `quarkus.flyway.migrate-at-start=true`. A migration that has
  been merged is never edited; changes are new forward migrations. CI runs Flyway `validate`.
  Hibernate only checks the schema (`quarkus.hibernate-orm.schema-management.strategy=validate`) and never
  changes it (ADR 0005).

## 5. Cross-cutting

### Errors (RFC 9457, ADR 0006)
- All errors are modelled as problem details: `type`, `title`, `status`, `detail`, `instance`,
  plus an `errors` extension with `{field, message}` for validation (FR-3, FR-4, FR-8 must name the
  field or the limit).
- One set of JAX-RS exception mappers in `shared` builds them. `/api` endpoints always answer with
  `application/problem+json`. HTML and HTMX requests (later) get an HTML fragment rendered from the same problem.
- Status codes: 400 syntactically malformed JSON; 404 unknown or not-owned id (FR-9); 422 validation,
  including a value of the wrong type for a known field (e.g. `"courseWeek": 2.5` or `"five"`, no
  coercion), invalid `page`, `size` or `week`, and `ownerId` in a note body (FR-9); 500 unexpected error with a
    generic `detail`. From S3a: 401 no valid token; from S3c: 403 missing role (FR-2, FR-9).
- `field` is the JSON property path (`title`, `tags`, `sourceLinks[1]`), never a Java parameter path
  such as `create.arg0.title`. Messages name the rule or limit and never repeat the submitted value (NFR-9).
- HTMX 2 does not swap 4xx responses by default. The base layout sets `htmx.config.responseHandling`
  so that 400, 404 and 422 responses are swapped into the form's error target. Browser tests check
  that the message is visible (FR-3, FR-4, FR-8).
- Sign-in errors use one generic message (FR-1). Not-owned notes and tags are 404, not 403 (FR-9).
- No stack traces or note content in responses (NFR-9).

Validation error:

```http
HTTP/1.1 422 Unprocessable Content
Content-Type: application/problem+json

{
  "type": "/problems/validation",
  "title": "Validation failed",
  "status": 422,
  "detail": "2 fields are invalid",
  "instance": "/api/notes",
  "errors": [
    {"field": "title", "message": "must not be blank"},
    {"field": "tags", "message": "at most 10 distinct tags are allowed"}
  ]
}
```

Not found (same body for an unknown id and another owner's id):

```http
HTTP/1.1 404 Not Found
Content-Type: application/problem+json

{
  "type": "/problems/not-found",
  "title": "Not found",
  "status": 404,
  "instance": "/api/notes/42"
}
```

### Validation
- Bean Validation on form objects for simple rules: required fields, week 1-26, URL scheme, max 10 tags
  (FR-3, FR-4, FR-8). Whitespace-only title or body is empty; body max 102,400 UTF-8 bytes (OQ-17).
- Tags are normalised to lowercase before validation and storage (FR-4).
- Database constraints repeat the critical rules (section 4).
- Markdown is rendered on the server with raw HTML disabled, then sanitised against an allow-list (FR-5).

### Logging
- JSON logs to stdout, one request id per request.
- Never logged: passwords, password hashes, tokens, note titles or bodies, tags, links (NFR-8, NFR-9).
  Logged: account id, endpoint, status, duration, sign-in failure and lockout events (FR-1).
- A test asserts that sample note content and passwords do not appear in captured logs (NFR-8, NFR-9).

### Configuration via environment
- All deploy-specific values come from environment variables through Quarkus config:
  database URL and credentials, JWT signing key, first-Admin login and initial password.
- No secrets in the repository or in `application.properties` (ADR 0004, NFR-1). Local development uses
  Dev Services for PostgreSQL; CI uses GitHub Actions secrets only where deployment needs them.
- Limits from requirements (5 attempts, 15 min, 8 h, 100 KB, 10 tags, 20 per page, max page size 100)
  are named config values with these defaults, so OQ answers change config, not code. Exception:
  string column lengths are fixed in the migration and in `@Size` (ADR 0005).
- On start-up, if no Admin exists, the app creates one from the first-Admin variables (section 2 of
  requirements).

### Test strategy
- Each FR acceptance criterion has at least one test tagged with the FR id (`@Tag("FR-3")`), so it can
  be run with `-Dgroups=FR-3`. CI runs all tests on every push and must be green (NFR-11).
- Unit tests: validation, tag normalisation, week-date derivation, progress percentage, lockout rules.
- `@QuarkusTest` + RestAssured against real PostgreSQL (Dev Services/Testcontainers): every endpoint,
  including role checks and session end on sign-out, disable and reset (FR-1, FR-2).
- Privacy tests: for each `user`-role endpoint, user B gets 404 or an empty result for user A's data (FR-9).
  From S3c: a user with only the `admin` role gets 403 on `user`-role endpoints; a user with only the `user` role
  gets 403 on `/api/admin/**`; a user with both roles sees only their own notes, never another user's;
  `/api/admin/stats` returns totals only (FR-10).
- Security tests: Markdown with `<script>`, raw HTML and `javascript:` links renders inert (FR-5).
- Flyway `validate` and the ArchUnit module rules run in CI (ADR 0003, section 2).
- A few browser tests (Playwright) for the HTMX flows: sign-in, create note with a validation error,
  search, set week status (ADR 0002). They run in a Maven profile `e2e`, as a separate CI job that
  installs the browsers; a failing browser test fails the build.
- Before week 7: one backup restore (NFR-6). In week 7: a load check with seeded NFR-3 data for
  NFR-4 covering search and the other main actions (profile per OQ-20).
- Security-related changes (FR-1, FR-2, FR-9, cookie and token handling) always get a human review
  before merge (ADR 0004).

## 6. Later (phases 3-6, not built in phase 2)

| Item | Where it fits | Notes |
|------|---------------|-------|
| L-1 MCP access (week 9) | New module `mcp`, depends on `note.api` and `auth`. MCP tools: search notes, read note, add note. | Same owner checks (FR-9) and validation (FR-3, FR-4) as the HTML endpoints, because it calls the same `note.api`. Non-browser clients send the JWT as a bearer token (ADR 0004). Problem details as JSON. |
| L-2 Semantic search (weeks 14-15) | New module `embedding`. `pgvector` extension in the same PostgreSQL, new table `note_chunk(note_id, owner_id, chunk, embedding)` added by a Flyway migration. | `note` publishes saved and deleted events through `note.api`; `embedding` updates chunks. Deleting a note deletes its chunks (FR-5). Every vector query filters by `owner_id` (FR-9). |
| L-3 Ask my notes (weeks 14-15) | New module `ask`, depends on `embedding` and `note.api`. | Retrieve the user's own chunks, call an LLM, cite note ids. Prompts and answers are note content, so they are not logged (NFR-9). LLM must fit NFR-1. |
| L-4 Quizzes (weeks 16-17) | New module `quiz`, depends on `note.api` and `ask`. | Needs its own FRs before design. |
| L-5 Personal agent (weeks 22-23) | External client using the `mcp` module. | No new server module unless new FRs require it. |
| L-6 Export as Markdown | New endpoint in `note`: `GET /notes/export` (zip). | Own notes only (FR-9). |

New modules follow the same rules: package by feature, `api`-only dependencies, no cycles, owner filter
on every query, new FRs and ADRs before code.

## 7. Open items affecting this design
- Hosting is decided in ADR 0007 (section 1.1). Still open:
  - the free off-VM backup target and arm64 images for Keycloak and Caddy (S7);
  - a $0 DNS name for the app and auth hosts (S9);
  - checking memory use against Oracle's idle-reclamation rule after deployment.

  Re-check prices and Always Free terms on 2027-06-08.
- Open questions that change sections 3-5 must be answered before the stage that needs them;
  docs/roadmap.md lists them per stage.
- ADR 0008 (OIDC with Keycloak) is accepted and supersedes ADR 0004. The session model in sections 3.2
  and 4 still follows ADR 0004 and is   rewritten in S5 and S6. ADR 0007 self-hosts Keycloak on the same
    VM within NFR-1 and NFR-5, so ADR 0008 stands.
- OQ-22 (small totals in `/api/admin/stats`) is open. OQ-23 is answered as FR-11 (learning status per note, stage S3d).
