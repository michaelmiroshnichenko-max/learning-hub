package dev.learninghub.shared;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A user that gets no explicit roles (e.g. self-registered) receives "user" through the realm default role. */
@QuarkusTest
@Tag("FR-1")
class DefaultRoleTest {

    private static final KeycloakTestClient KEYCLOAK = new KeycloakTestClient();

    @Test
    void newUserWithoutExplicitRolesHasUserRole() {
        String username = "newcomer-" + UUID.randomUUID().toString().substring(0, 8);
        String location = createUser(username);
        try {
            given().auth().oauth2(KEYCLOAK.getAccessToken(username, username, TestUser.API_CLIENT,
                            TestUser.API_CLIENT_SECRET))
                    .when().get("/api/me")
                    .then().statusCode(200)
                    .body("username", equalTo(username))
                    .body("roles", hasItem("user"));
        } finally {
            given().auth().oauth2(KEYCLOAK.getAdminAccessToken()).when().delete(location).then().statusCode(204);
        }
    }

    private static String createUser(String username) {
        Map<String, Object> user = Map.of(
                "username", username,
                "email", username + "@learning-hub.test",
                "firstName", username,
                "lastName", "Test",
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(Map.of("type", "password", "value", username, "temporary", false)));
        return given().auth().oauth2(KEYCLOAK.getAdminAccessToken())
                .contentType(ContentType.JSON)
                .body(user)
                .when().post(KEYCLOAK.getAuthServerBaseUrl() + "/admin/realms/learning-hub/users")
                .then().statusCode(201)
                .extract().header("Location");
    }
}
