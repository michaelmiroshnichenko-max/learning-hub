package dev.learninghub.shared;

import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Set;
import org.eclipse.microprofile.jwt.Claims;
import org.eclipse.microprofile.jwt.JsonWebToken;

/** The signed-in user as seen in the access token (FR-1). Returns nothing about other accounts. */
@Path("/api/me")
public class MeResource {

    public record Me(String sub, String username, List<String> roles) {
    }

    private final JsonWebToken jwt;
    private final SecurityIdentity identity;

    public MeResource(JsonWebToken jwt, SecurityIdentity identity) {
        this.jwt = jwt;
        this.identity = identity;
    }

    @GET
    @Authenticated
    @Produces(MediaType.APPLICATION_JSON)
    public Me get() {
        return me(jwt, identity.getRoles());
    }

    static Me me(JsonWebToken jwt, Set<String> roles) {
        String subject = jwt.getSubject();
        // Fail closed: without a subject the caller cannot be tied to an account.
        if (subject == null || subject.isBlank()) {
            throw new NotAuthorizedException(Response.status(Response.Status.UNAUTHORIZED).build());
        }
        String username = jwt.getClaim(Claims.preferred_username.name());
        if (username == null) {
            // Tokens with only the microprofile-jwt scope (e.g. Keycloak Dev Services) carry the login in upn.
            username = jwt.getClaim(Claims.upn.name());
        }
        return new Me(subject, username, roles.stream().sorted().toList());
    }
}
