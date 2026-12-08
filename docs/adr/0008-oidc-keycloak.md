# 8. Authentication: OIDC with Keycloak

Date: 2026-12-03

## Status

Accepted. Supersedes ADR 0004.

## Context

ADR 0004 (Proposed) chose own accounts with SmallRye JWT. That design makes the application implement
sign-in, lockout, password hashing, the inactivity timeout, session revocation and account admin itself
(FR-1, FR-2), all of it security-critical code written by the agent. Keycloak provides these features and
was rejected in ADR 0004 only because of hosting cost and cold start (NFR-1, NFR-5). Roadmap S3a-S3c move
identity to OIDC with Keycloak; S7 (ADR 0007) checks that Keycloak hosting fits NFR-1 and NFR-5.

Feature modules already get the current user only through the current-user lookup in `shared`
(architecture section 2), so they do not depend on how the token is issued.

## Decision

Use OIDC with Keycloak. The application is a resource server: Keycloak signs the tokens, the app only
verifies them. As implemented in S3a:

- Extension `quarkus-oidc` with `quarkus.oidc.application-type=service` (bearer tokens) and client
  `learning-hub-api`. The browser code flow with a session cookie follows in S5 (moved to S4H, see the
  amendment below).
- `quarkus.oidc.auth-server-url` is not set in config. In dev and test, Keycloak Dev Services start with the
  project realm `learning-hub` from `src/dev/keycloak/learning-hub-realm.json`, a file-system path outside
  the jar. Outside dev/test the URL and client secret come only from the environment
  (`QUARKUS_OIDC_AUTH_SERVER_URL`, `QUARKUS_OIDC_CREDENTIALS_SECRET`). The dev-only secret `secret` is set
  only in `%dev` and `%test`.
- The realm has the realm roles `user` and `admin`; the default role `default-roles-learning-hub` grants
  `user`. Dev/test users alice (user, admin), bob (user) and carol (user) have fixed ids; password =
  username. No real password is committed.
- `quarkus.oidc.token.principal-claim=sub`: the principal name is the token subject.
- `quarkus.security.jaxrs.deny-unannotated-endpoints=true`: every JAX-RS endpoint needs `@RolesAllowed`,
  `@Authenticated` or `@PermitAll`. Without a valid token every `/api` endpoint except `/api/info` returns
  401 (FR-1).
- `GET /api/me` (`@Authenticated`) returns `{sub, username, roles}` from the token. A token without a
  subject gets 401.
- Tests sign in with real Dev Services tokens (`KeycloakTestClient`, `TestUser`). Security is never disabled
  in tests.
- Lockout, inactivity timeout, password policy and hashing, sign-out and session revocation are Keycloak
  realm settings (S5). Account create, disable and password reset are done in Keycloak (S6).

### Amendment 2026-12-08 (S4H): browser sign-in

- The default tenant is `hybrid` with client `learning-hub-web` (confidential, standard flow only, exact
  redirect URIs `http://localhost:8080/auth/callback` and `…:8081/auth/callback`). Pages without a session
  redirect to Keycloak; `authentication.redirect-path=/auth/callback`, `restore-path-after-redirect=true`,
  `token-state-manager.split-tokens=true`; `%prod` forces a `Secure` cookie. A request with
  `Authorization: Bearer` on a page is a bearer request.
- `roles.source=accesstoken`: the realm puts roles only into the access token. `CurrentUser` is unchanged
  (the injected `JsonWebToken` is the access token in the code flow).
- The JSON API keeps bearer only: a second tenant `api` (`application-type=service`, client
  `learning-hub-api`, `tenant-paths=/api/*`). It never redirects and ignores the session cookie.
  `permission.auth-mechanism=bearer` alone is not enough, because in hybrid mode the one OIDC mechanism
  picks the code flow when there is no bearer header (tested in `ApiBearerOnlyTest`).
- `learning-hub-api` keeps direct grant (tests, scripts) and loses the standard flow; `learning-hub-web`
  has no direct grant. In prod `QUARKUS_OIDC_CREDENTIALS_SECRET` is the `learning-hub-web` secret, which also
  encrypts the session cookie.
- Page paths (`/`, `/notes`, `/notes/*`) are `authenticated` at the HTTP layer, so the redirect happens
  before JAX-RS. A signed-in user without an account gets an HTML 401 page, not a redirect loop.
- Still S5: logout, CSRF token, expired-session handling for htmx requests and realm hardening.

## Subject mapping

Decided for S3b.

- `account` gets a new column `subject text NOT NULL UNIQUE` holding the token `sub`. `account.id` stays an
  internal uuid, and every `owner_id` stays a uuid foreign key to `account.id`.
- `CurrentUser` (in `shared`) reads the subject from the principal and looks up the account by `subject`.
  It returns `account.id`; feature modules never see the subject.
- An unknown subject gets 401. The app never creates an account on first sign-in.
- The `learninghub.dev.current-user-id` fallback is removed. No config key can bypass sign-in.
- There is no production data and Dev Services create a fresh database on every start, so there is no data
  migration. The new migration `V4` only adds `account.subject` and must pass both on an empty database and
  on a database with dev seed data.
- Dev seed (`db/dev-seed`, `%dev`): its owners become the realm users alice and bob (`subject` = their
  realm ids). `dev-user` (`…000d`) and `other-user` (`…000e`) are removed; their data is deleted and
  reseeded for alice and bob.
- Test seed (`db/seed`, `%test`): accounts map to the realm users the tests sign in with.

Rejected options:

- **`sub` as `account.id`.** The `sub` format depends on the OIDC provider. Keycloak uses uuids, but the
  provider is revisited in week 7 (S7), and other providers use strings that are not uuids. Changing it
  would mean rewriting every `owner_id` and foreign key. With a separate column only `account.subject`
  changes.
- **Link by login (`preferred_username`).** A username can be changed in Keycloak and could later be given
  to another person, who would then own the previous user's notes (FR-9). Login rules are still open
  (OQ-16). `sub` is stable and unique per provider.

## Consequences

- No sign-in, lockout or password code in the app; FR-1 and FR-2 rules are realm settings that need tests
  against Dev Services Keycloak and a human review (S5, S6).
- Keycloak is a second service: about 0.5-1 GB memory, its own cold start and backups. If S7 finds no
  free-tier host that meets NFR-1 and NFR-5, this ADR is revisited. Feature modules do not change, because
  they only use the current-user lookup.
- Keycloak can end sessions; short access tokens (realm `accessTokenLifespan` 300 s) limit how long a
  revoked session keeps working with the bearer API.
- Every Keycloak user who should use the hub needs an `account` row with its subject before the first
  request; S6 defines how Admins create it. Until then such a user gets 401.
- One query per request to resolve the subject; `account.subject` is unique, so it is indexed.
- The same bearer tokens can later authenticate MCP and agent clients (L-1, L-5).
