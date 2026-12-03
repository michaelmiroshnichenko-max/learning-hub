package dev.learninghub.shared;

import static dev.learninghub.TestUser.ALICE;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.quarkus.security.UnauthorizedException;
import java.util.Set;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@QuarkusTest
@Tag("FR-1")
class MeResourceTest {

    @Test
    void withoutTokenReturns401() {
        given()
                .when().get("/api/me")
                .then()
                .statusCode(401);
    }

    @Test
    void returnsSubjectUsernameAndRolesFromToken() {
        String token = ALICE.token();

        given()
                .auth().oauth2(token)
                .when().get("/api/me")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("sub", equalTo(TestUser.subjectOf(token)))
                .body("sub", equalTo("a11ce000-0000-4000-8000-000000000001"))
                .body("username", equalTo("alice"))
                .body("roles", hasItems("user", "admin"));
    }

    @Test
    void tokenWithoutSubjectFailsClosed() {
        assertThrows(UnauthorizedException.class, () -> new CurrentUser(new TokenWithoutClaims(), null).subject());
    }

    private static final class TokenWithoutClaims implements JsonWebToken {

        @Override
        public String getName() {
            return "alice";
        }

        @Override
        public Set<String> getClaimNames() {
            return Set.of();
        }

        @Override
        public <T> T getClaim(String claimName) {
            return null;
        }
    }
}
