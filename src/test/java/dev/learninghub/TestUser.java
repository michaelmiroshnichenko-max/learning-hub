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
 * admin), bob, carol and dave (user), erin (admin only: she lacks the default role, which grants user). Tests sign
 * in with real access tokens. The token subject is the fixed Keycloak user id; it is mapped to an {@code account}
 * row by {@code account.subject} (ADR 0008). The account id is deliberately different from the subject, so code
 * that uses the subject as an owner id fails. alice, bob and carol have accounts (seeded from db/seed, created here
 * if missing); erin's account is created here, so her 403s come from the role check, not from a missing account;
 * dave has none and must get 401.
 */
public enum TestUser {

    ALICE("alice", "a11ce000-0000-4000-8000-000000000001", "7e570000-0000-4000-8000-0000000a11ce"),
    BOB("bob", "b0b00000-0000-4000-8000-000000000002", "7e570000-0000-4000-8000-000000000b0b"),
    CAROL("carol", "ca201000-0000-4000-8000-000000000003", "7e570000-0000-4000-8000-00000ca201aa"),
    DAVE("dave", "da7e0000-0000-4000-8000-000000000004", null),
    ERIN("erin", "e1250000-0000-4000-8000-000000000005", "7e570000-0000-4000-8000-0000000e1250");

    /** The bearer / direct-grant client; the browser client learning-hub-web has no direct grant (S4H). */
    public static final String API_CLIENT = "learning-hub-api";
    public static final String API_CLIENT_SECRET = "secret";

    private static final KeycloakTestClient KEYCLOAK = new KeycloakTestClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<TestUser> WITH_ACCOUNT = ConcurrentHashMap.newKeySet();

    private final String username;
    private final String subject;
    private final String accountId;

    TestUser(String username, String subject, String accountId) {
        this.username = username;
        this.subject = subject;
        this.accountId = accountId;
    }

    public String username() {
        return username;
    }

    /** The fixed Keycloak user id, i.e. the token {@code sub}. Never an owner id. */
    public String subject() {
        return subject;
    }

    /** A fresh access token; tokens are short-lived, so they are not cached. */
    public String token() {
        return KEYCLOAK.getAccessToken(username, username, API_CLIENT, API_CLIENT_SECRET);
    }

    /** The {@code account.id} (owner id) of this user, with its account row created if missing. */
    public String id() {
        if (accountId == null) {
            throw new IllegalStateException(username + " has no account by design");
        }
        if (WITH_ACCOUNT.add(this)) {
            ensureAccount(accountId, username, subject);
        }
        return accountId;
    }

    /** Sends this user's bearer token with every RestAssured request until {@link #signOut()}. */
    public void signIn() {
        if (accountId != null) {
            id();
        }
        // RequestSpecBuilder starts from the current global spec; without this a second sign-in adds a second
        // Authorization header and the previous user stays signed in.
        signOut();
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

    private static void ensureAccount(String id, String login, String subject) {
        DataSource dataSource = Arc.container().select(DataSource.class).get();
        try {
            TestDb.execute(dataSource,
                    "INSERT INTO account (id, login, subject) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                    UUID.fromString(id), login, subject);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
