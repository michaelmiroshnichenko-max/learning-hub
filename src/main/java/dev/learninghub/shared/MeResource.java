package dev.learninghub.shared;

import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/**
 * The signed-in user as seen in the access token (FR-1). Returns nothing about other accounts and needs no account
 * row: it only echoes the token, read through {@link CurrentUser}.
 */
@Path("/api/me")
public class MeResource {

    public record Me(String sub, String username, List<String> roles) {
    }

    private final CurrentUser currentUser;
    private final SecurityIdentity identity;

    public MeResource(CurrentUser currentUser, SecurityIdentity identity) {
        this.currentUser = currentUser;
        this.identity = identity;
    }

    @GET
    @Authenticated
    @Produces(MediaType.APPLICATION_JSON)
    public Me get() {
        return new Me(currentUser.subject(), currentUser.username(), identity.getRoles().stream().sorted().toList());
    }
}
