package dev.learninghub;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.Arc;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.sql.DataSource;

/**
 * Users of the project realm {@code src/dev/keycloak/learning-hub-realm.json} (password = username): alice (user,
 * admin), bob (user), carol (user). Tests sign in with real access tokens. Until S3b maps subjects to accounts, the
 * fixed Keycloak user id (the token subject) is used as {@code account.id}; the row is created on first use.
 */
public enum TestUser {

    ALICE("alice", "a11ce000-0000-4000-8000-000000000001"),
    BOB("bob", "b0b00000-0000-4000-8000-000000000002"),
    CAROL("carol", "ca201000-0000-4000-8000-000000000003");

    private static final KeycloakTestClient KEYCLOAK = new KeycloakTestClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<TestUser> WITH_ACCOUNT = ConcurrentHashMap.newKeySet();

    private final String username;
    private final String id;

    TestUser(String username, String id) {
        this.username = username;
        this.id = id;
    }

    public String username() {
        return username;
    }

    /** A fresh access token; tokens are short-lived, so they are not cached. */
    public String token() {
        return KEYCLOAK.getAccessToken(username);
    }

    /** The account id of this user (its fixed Keycloak id), with its account row created if missing. */
    public String id() {
        if (WITH_ACCOUNT.add(this)) {
            ensureAccount(id, username);
        }
        return id;
    }

    /** Sends this user's bearer token with every RestAssured request until {@link #signOut()}. */
    public void signIn() {
        id();
        RestAssured.requestSpecification = new RequestSpecBuilder().addHeader("Authorization", "Bearer " + token())
                .build();
    }

    public static void signOut() {
        RestAssured.requestSpecification = null;
    }

    public static String subjectOf(String token) {
        String[] parts = token.split("\\.");
        try {
            Object subject = JSON.readValue(Base64.getUrlDecoder().decode(parts[1]), Map.class).get("sub");
            if (subject == null) {
                throw new IllegalStateException("Access token has no sub claim");
            }
            return subject.toString();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read access token payload", e);
        }
    }

    private static void ensureAccount(String id, String login) {
        DataSource dataSource = Arc.container().select(DataSource.class).get();
        try {
            TestDb.execute(dataSource, "INSERT INTO account (id, login) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    UUID.fromString(id), login);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
