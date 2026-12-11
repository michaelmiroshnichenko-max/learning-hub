# Local deployment stack

Runs the JVM image with PostgreSQL and Keycloak in production mode (no Dev Services,
Keycloak `start`, not `start-dev`). For local testing only: it imports the dev realm
`src/dev/keycloak/learning-hub-realm.json` with known passwords. Never use it in production.

## Setup

1. Copy `deploy/.env.example` to `deploy/.env` (ignored by git) and fill in every value.
   `QUARKUS_OIDC_CREDENTIALS_SECRET` must be `secret`, the client secret in the dev realm.
2. Build the app and the image:

   ```shell
   ./mvnw package
   docker build -f src/main/docker/Dockerfile.jvm -t learning-hub:local .
   ```

## Run

```shell
docker compose -f deploy/compose.local.yaml --env-file deploy/.env up -d
curl http://localhost:8080/q/health/ready
```

With Podman, use `podman build` and `podman compose` with the same arguments.

- App: http://localhost:8080 (Flyway migrates at start)
- Keycloak: http://localhost:8180 (admin console with `KC_BOOTSTRAP_ADMIN_*`)
- `/q/health/ready` is `UP` only while the database is reachable, otherwise `DOWN` (503).
- The database has no seed data, so users can sign in but have no account yet.

Stop with `docker compose -f deploy/compose.local.yaml down`. Add `-v` to delete the database volume.
