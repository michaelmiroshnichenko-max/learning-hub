package dev.learninghub.shared;

import static dev.learninghub.TestUser.ALICE;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;

import dev.learninghub.TestBrowser;
import dev.learninghub.TestUser;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.net.URL;
import org.htmlunit.WebClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The JSON API stays bearer-only after the pages got the code flow (S4H, ADR 0008): {@code /api/*} is pinned to
 * the bearer mechanism, so it never redirects to Keycloak and never accepts the session cookie.
 */
@QuarkusTest
@Tag("FR-1")
class ApiBearerOnlyTest {

    @TestHTTPResource("/notes")
    URL notes;

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Test
    void fr1_apiWithoutTokenIs401WithoutRedirect() {
        given().redirects().follow(false)
                .when().get("/api/notes")
                .then().statusCode(401)
                .contentType("application/problem+json")
                .header("Location", nullValue())
                .header("WWW-Authenticate", containsString("Bearer"));
    }

    @Test
    void fr1_apiIgnoresTheBrowserSessionCookie() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            TestBrowser.signIn(browser, notes, "alice", "alice");
            String cookies = TestBrowser.cookieHeader(browser);

            given().redirects().follow(false).header("Cookie", cookies)
                    .when().get("/notes")
                    .then().statusCode(200);
            given().redirects().follow(false).header("Cookie", cookies)
                    .when().get("/api/notes")
                    .then().statusCode(401)
                    .header("Location", nullValue());
        }
    }

    @Test
    void fr1_publicResourcesNeedNoSignIn() {
        given().when().get("/api/info").then().statusCode(200);
        given().when().get("/q/health").then().statusCode(200);
        given().when().get("/static/app.css").then().statusCode(200);
        given().when().get("/_static/htmx.org/2.0.11/dist/htmx.min.js").then().statusCode(200);
    }

    @Test
    void fr1_apiClientBearerTokenWorksOnApiAndPages() {
        ALICE.signIn();

        given().accept(ContentType.JSON).when().get("/api/notes").then().statusCode(200);
        given().accept(ContentType.HTML).redirects().follow(false).when().get("/notes")
                .then().statusCode(200)
                .contentType(ContentType.HTML);
    }
}
