package dev.learninghub.shared;

import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.RequestScoped;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.Claims;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * The only source of the current owner (architecture section 2, ADR 0008 "Subject mapping"). Reads the token
 * subject and returns the {@code account.id} whose {@code subject} matches, looked up once per request. A missing
 * subject or a subject without an account gives 401; no account is ever created here. Feature modules see only
 * {@link #id()}; the subject and other token claims stay inside {@code shared}.
 */
@RequestScoped
public class CurrentUser {

    private final JsonWebToken jwt;
    private final EntityManager entityManager;
    private UUID id;

    public CurrentUser(JsonWebToken jwt, EntityManager entityManager) {
        this.jwt = jwt;
        this.entityManager = entityManager;
    }

    /** The current user's {@code account.id}, i.e. the owner id for every feature query. */
    public UUID id() {
        if (id == null) {
            id = lookUp(subject());
        }
        return id;
    }

    /** The token subject; fails closed when the token has none. Not for feature modules. */
    String subject() {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw unauthorized();
        }
        return subject;
    }

    /** The login from the token, or null; feature pages show it in the header (S4H). */
    public String username() {
        String username = jwt.getClaim(Claims.preferred_username.name());
        // Tokens with only the microprofile-jwt scope (e.g. Keycloak Dev Services) carry the login in upn.
        return username != null ? username : jwt.getClaim(Claims.upn.name());
    }

    private UUID lookUp(String subject) {
        List<?> ids = entityManager
                .createNativeQuery("SELECT CAST(id AS text) FROM account WHERE subject = :subject")
                .setParameter("subject", subject)
                .getResultList();
        if (ids.isEmpty()) {
            throw unauthorized();
        }
        return UUID.fromString(ids.getFirst().toString());
    }

    /** Same exception as a missing token, so every 401 gets the {@code WWW-Authenticate: Bearer} challenge. */
    private static UnauthorizedException unauthorized() {
        return new UnauthorizedException();
    }
}
