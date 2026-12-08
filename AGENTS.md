# AGENTS.md

## Commands
- Build and run all tests: `./mvnw verify` (Windows: `.\mvnw.cmd verify` with `JAVA_HOME` = JDK 25)
- Run one test class: `./mvnw test -Dtest=InfoResourceTest`
- Run tests for one FR: `./mvnw verify -Dgroups=FR-3`
- Dev mode with live reload: `./mvnw quarkus:dev` -> http://localhost:8080
- Health: `GET /q/health` · OpenAPI: `/q/openapi` · Swagger UI (dev only): `/q/swagger-ui`
- Package: `./mvnw package` -> `target/quarkus-app/quarkus-run.jar`

## Stack
- Java 25, Maven (wrapper), Quarkus 3.40.1.2 (platform BOM; do not upgrade to 4.x without an ADR)
- Extensions: `rest-jackson`, `rest-qute`, `smallrye-health`, `smallrye-openapi`
- Tests: JUnit 5, `@QuarkusTest`, RestAssured, `quarkus-test-keycloak-server`: sign in with real Dev Services
  tokens via `TestUser.ALICE.signIn()` (`src/test/java/dev/learninghub/TestUser.java`). Never disable security in tests
  (`quarkus.oidc.enabled=false`, `@TestSecurity(authorizationEnabled = false)`). Browser sign-in tests use HtmlUnit
  via `TestBrowser` (code flow against Dev Services Keycloak)
- From S3a: `quarkus-oidc`. `quarkus.oidc.auth-server-url` is not set in config: Keycloak
  Dev Services run in dev/test (Docker required); outside dev/test it comes from env. Every JAX-RS endpoint needs
  `@RolesAllowed`, `@Authenticated` or `@PermitAll` (`deny-unannotated-endpoints=true`)
- From S4H (ADR 0008 amendment): default tenant `hybrid` (pages: code flow, client `learning-hub-web`, callback
  `/auth/callback`); tenant `api` (`service`, `tenant-paths=/api/*`, client `learning-hub-api`) keeps `/api`
  bearer-only. Test tokens come from `learning-hub-api` (direct grant); `learning-hub-web` has no direct grant
- Dev/test realm `learning-hub`: `src/dev/keycloak/learning-hub-realm.json` (outside the jar; clients
  `learning-hub-api` and `learning-hub-web`, dev-only secret `secret`). Users alice (user, admin), bob, carol, dave (user) with fixed ids;
  password = username. Prod: `QUARKUS_OIDC_AUTH_SERVER_URL`, `QUARKUS_OIDC_CREDENTIALS_SECRET` env only
- From S3b (ADR 0008): `shared/CurrentUser` (`@RequestScoped`) is the only source of the owner: token `sub` ->
  `account.subject` -> `account.id`. Missing or unknown subject -> 401, never auto-created; no dev fallback.
  Feature code gets `currentUser.id()` and passes the owner explicitly; never read the token or principal elsewhere
- Dev data: alice (150 notes, 25 tags) and bob (20 notes, 5 tags), password = username; `account.id` != subject.
  Tests: `TestUser` (alice, bob, carol with accounts from `db/seed`; dave has none)
- From S1 (ADR 0003, 0005): PostgreSQL, Flyway, Hibernate ORM with Panache, Hibernate Validator
- From S1: commonmark-java + OWASP java-html-sanitizer render note bodies to safe `bodyHtml` (FR-5)
- From S4H (ADR 0002): Qute pages (`@CheckedTemplate`, fragments `method$id` for htmx) + htmx 2.0.11 from
  `org.mvnpm:htmx.org` (`/_static/htmx.org/2.0.11/dist/htmx.min.js`). Use htmx 2 syntax only, never htmx 4.
  Qute escapes by default; `.raw` is allowed only on the sanitized `bodyHtml`, nowhere else
- Surefire/failsafe and `quarkus:dev` run with `-Duser.timezone=UTC` (PostgreSQL rejects some legacy JVM zone ids)
- OpenAPI is written to `docs/openapi/` on every build; commit it with API changes
- Planned in later stages (do not add early): SmallRye JWT (S5), Docker, CI
- Use Quarkus APIs (Jakarta REST, CDI, MicroProfile Config). No Spring-style code or annotations.

## Project structure
```
src/main/java/dev/learninghub/
  shared/      cross-cutting: problem details, current user, layout, /api/info
  account/     FR-2  (later)
  auth/        FR-1  (later)
  note/        FR-3..FR-7, FR-9, FR-11 (later)
  progress/    FR-8  (later)
src/main/resources/application.properties
src/test/java/dev/learninghub/<module>/   tests mirror the main package
docs/        vision, requirements, architecture, roadmap, adr/
```
- Package by feature. A module exposes only its `api` sub-package; everything else is internal.
- Allowed dependencies: `auth -> account`, `progress -> note`, every module -> `shared`.
  `shared` depends on no feature module. No cycles. See docs/architecture.md section 2.

## Code style
- Constructor injection, `final` fields, records for response bodies, explicit `@Produces`.
- Config through `@ConfigProperty`; no hard-coded deploy values. Example (`shared/InfoResource.java`):
```java
@Path("/api/info")
public class InfoResource {

    public record Info(String name, String version) {
    }

    private final Info info;

    public InfoResource(
            @ConfigProperty(name = "quarkus.application.name") String name,
            @ConfigProperty(name = "quarkus.application.version") String version) {
        this.info = new Info(name, version);
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Info get() {
        return info;
    }
}
```
- Formatting follows `.editorconfig` (UTF-8, LF, 4 spaces). Comment only non-obvious code.

## Database
- Flyway owns the schema: SQL in `src/main/resources/db/migration/V<n>__<description>.sql` (ADR 0003).
- Hibernate only validates: `quarkus.hibernate-orm.schema-management.strategy=validate`, never `update` or `drop-and-create`.
- Never edit a merged migration; add a new one. `note`, `tag` and `source_link` use `PanacheEntity` with sequences `<table>_seq`, `INCREMENT BY 50`; uuid and composite-key tables use `PanacheEntityBase` (ADR 0005).
- Every query on `note`, `tag` and other user data filters by `owner_id`; never call `findById`, `listAll`
  or `count` without it. Unknown or not-owned id -> 404 (FR-9).
- Entities stay inside the module; resources take and return DTO records (ADR 0006).
- No N+1: list endpoints load relations (tags) for the whole page in one query, never per row.
- Tests run against PostgreSQL via Dev Services (Docker required). No H2 or other in-memory database.
- Seed data lives only in `src/main/resources/db/dev-seed` and is loaded only in `%dev`
  (`%dev.quarkus.flyway.locations`). Tests create their own data; never rely on dev seed rows in tests.

## Testing
- Test first: write a failing test, see it fail, then implement.
- Endpoint tests: `@QuarkusTest` + RestAssured, named `<Class>Test`, in the same package.
- Every FR test has a JUnit tag with the FR id, e.g. `@Tag("FR-3")`.
- `./mvnw verify` must pass before every commit.

## Git workflow
- One roadmap stage = one branch = one PR into `main`; CI green before merge.
- Small commits with imperative messages. Record AI credits used in the PR description.
- Changes to FR-1, FR-2, FR-9, cookies or tokens need a human review before merge.

## Boundaries
- Never commit secrets, `.env` files or a `plan/` folder. Config secrets come from env variables.
- Never edit a merged Flyway migration; add a new `V<n>__<description>.sql` instead.
- Do not add dependencies, extensions or modules outside the current stage's scope.
- Do not change docs/adr decisions in code; propose a new ADR instead.
- Ask before deleting files, changing `pom.xml` versions or the module dependency rules.
