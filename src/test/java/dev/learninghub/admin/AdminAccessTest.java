package dev.learninghub.admin;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.TestUser.ERIN;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * S3c: GET /api/admin/stats needs the admin role and returns totals only (FR-10, OQ-22). The realm role for
 * learners is "user" (ADR 0008), not "learner" as in roadmap.md and architecture.md.
 */
@QuarkusTest
@Tag("FR-10")
class AdminAccessTest {

    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Set<String> STATS_FIELDS = Set.of("accounts", "enabledAccounts", "notes", "tags");

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    // FR-2: erin is the admin-only actor; the realm default role (which grants "user") must not reach her token
    @Test
    @Tag("FR-2")
    void adminOnlyHasAdminRoleWithoutUserRole() {
        ERIN.signIn();

        given().when().get("/api/me")
                .then()
                .statusCode(200)
                .body("username", equalTo("erin"))
                .body("roles", hasItem("admin"))
                .body("roles", not(hasItem("user")));
    }

    // FR-1, FR-10
    @Test
    void anonymousCannotGetStats() {
        given().when().get("/api/admin/stats")
                .then().statusCode(401).contentType(PROBLEM_JSON);
    }

    // FR-2, FR-10
    @Test
    @Tag("FR-2")
    void bobCannotGetStats() {
        BOB.signIn();

        given().when().get("/api/admin/stats")
                .then().statusCode(403).contentType(PROBLEM_JSON).body("status", equalTo(403));
    }

    // FR-9, FR-10
    @Test
    @Tag("FR-9")
    void adminOnlyGetsStatsTotalsOnly() {
        assertStatsAreTotalsOnly(ERIN);
    }

    // FR-9, FR-10
    @Test
    @Tag("FR-9")
    void aliceGetsStatsTotalsOnly() {
        assertStatsAreTotalsOnly(ALICE);
    }

    private static void assertStatsAreTotalsOnly(TestUser admin) {
        BobsData bobs = bobCreatesNote();

        admin.signIn();
        Response response = given().accept(ContentType.JSON).when().get("/api/admin/stats");

        response.then().statusCode(200).contentType(ContentType.JSON);
        Map<String, Object> stats = response.jsonPath().getMap("$");
        assertEquals(STATS_FIELDS, stats.keySet());
        for (String field : STATS_FIELDS) {
            Number total = assertInstanceOf(Number.class, stats.get(field), field);
            assertTrue(total.longValue() >= 0, field);
        }
        assertTrue(((Number) stats.get("notes")).longValue() >= 1);
        assertTrue(((Number) stats.get("tags")).longValue() >= 1);
        String raw = response.asString();
        for (String secret : List.of(bobs.title(), bobs.body(), bobs.tag(), BOB.id(), BOB.subject(), "bob")) {
            assertFalse(raw.contains(secret), () -> "stats leak " + secret);
        }
    }

    private static BobsData bobCreatesNote() {
        BOB.signIn();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        BobsData data = new BobsData("bob-title-" + suffix, "bob-body-" + suffix, "bob-tag-" + suffix);
        given().contentType(ContentType.JSON)
                .body(Map.of("title", data.title(), "body", data.body(), "tags", List.of(data.tag())))
                .when().post("/api/notes")
                .then().statusCode(201);
        TestUser.signOut();
        return data;
    }

    private record BobsData(String title, String body, String tag) {
    }
}
