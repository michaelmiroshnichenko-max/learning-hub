# Learning Hub

[![CI](https://github.com/michaelmiroshnichenko-max/learning-hub/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/michaelmiroshnichenko-max/learning-hub/actions/workflows/ci.yml)

Personal learning notes and course progress tracker. Quarkus 3.40 on Java 25.
See [docs/vision.md](docs/vision.md), [docs/architecture.md](docs/architecture.md) and
[docs/roadmap.md](docs/roadmap.md).

## Prerequisites

- JDK 25 (`JAVA_HOME` must point to it)
- No Maven install needed: use the Maven wrapper (`./mvnw`, or `.\mvnw.cmd` on Windows)

## Build and test

```shell
./mvnw verify
```

On Windows (PowerShell):

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-25'
.\mvnw.cmd verify
```

## Run in dev mode

```shell
./mvnw quarkus:dev
```

The app listens on http://localhost:8080 with live reload.

| URL | Purpose |
|-----|---------|
| http://localhost:8080/api/info | Application name, version and commit |
| http://localhost:8080/q/health | Health check (liveness and readiness) |
| http://localhost:8080/q/openapi | OpenAPI document |
| http://localhost:8080/q/swagger-ui | Swagger UI (dev mode only) |
| http://localhost:8080/q/dev-ui | Quarkus Dev UI (dev mode only) |

## Dev data

In dev mode only, Flyway loads `src/main/resources/db/dev-seed/R__dev_seed.sql` into the Dev Services database.
The seed contains invented study notes (Java, Quarkus, PostgreSQL, AI agents, RAG) with Markdown bodies,
dates from the last 90 days, and edge cases: a note with 10 tags, two 200-character titles (one Cyrillic) and
untagged notes. It never runs in tests or production. Flyway reruns it only when the file changes, and each run resets both owners' notes and tags.

| Owner (login = password) | `account.id` | `account.subject` (realm user id) | Notes | Tags |
|--------------------------|--------------|-----------------------------------|-------|------|
| `alice` | `d0000000-0000-4000-8000-0000000a11ce` | `a11ce000-0000-4000-8000-000000000001` | 150 | 25 |
| `bob` | `d0000000-0000-4000-8000-000000000b0b` | `b0b00000-0000-4000-8000-000000000002` | 20 | 5 |

Sign in as alice or bob (password = username) against the Keycloak Dev Services realm `learning-hub` and send the
access token as `Authorization: Bearer <token>`; there is no dev fallback user (ADR 0008). The token subject is
mapped to the account by `account.subject`; `account.id` differs from it on purpose. `carol` and `dave` have no
dev account and get 401 on the note and tag API. bob reuses some of alice's tag names and titles so you can check
that one owner never sees the other's data (FR-9).

```shell
# Keycloak URL: Dev UI > Keycloak, or the "Dev Services for Keycloak started" log line
curl -s -d grant_type=password -d client_id=learning-hub-api -d client_secret=secret \
  -d username=alice -d password=alice <keycloak-url>/realms/learning-hub/protocol/openid-connect/token
```

## Run the packaged app

```shell
./mvnw package
java -jar target/quarkus-app/quarkus-run.jar
```

## Contributing

Agent and contributor rules are in [AGENTS.md](AGENTS.md).
