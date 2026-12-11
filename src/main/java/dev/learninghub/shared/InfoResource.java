package dev.learninghub.shared;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Path("/api/info")
@PermitAll
public class InfoResource {

    public record Info(String name, String version, String commit) {
    }

    private final Info info;

    public InfoResource(
            @ConfigProperty(name = "quarkus.application.name") String name,
            @ConfigProperty(name = "quarkus.application.version") String version,
            @ConfigProperty(name = "learninghub.commit") String commit) {
        this.info = new Info(name, version, commit);
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Info get() {
        return info;
    }
}
