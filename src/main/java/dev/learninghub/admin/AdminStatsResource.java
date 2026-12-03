package dev.learninghub.admin;

import dev.learninghub.account.api.AccountCounts;
import dev.learninghub.note.api.NoteCounts;
import dev.learninghub.shared.problem.Problem;
import dev.learninghub.shared.problem.ProblemExceptionMappers;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** System statistics for Admins: totals over all users only, never per-user values (FR-10, FR-9, OQ-22). */
@Path("/api/admin/stats")
@Tag(name = "Admin")
@RolesAllowed("admin")
public class AdminStatsResource {

    public record Stats(long accounts, long enabledAccounts, long notes, long tags) {
    }

    private final AccountCounts accountCounts;
    private final NoteCounts noteCounts;

    public AdminStatsResource(AccountCounts accountCounts, NoteCounts noteCounts) {
        this.accountCounts = accountCounts;
        this.noteCounts = noteCounts;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Totals of accounts, enabled accounts, notes and tags over all users (FR-10)")
    @APIResponse(responseCode = "200", description = "Totals only", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Stats.class)))
    @APIResponse(responseCode = "401", description = "Not signed in", content = @Content(
            mediaType = ProblemExceptionMappers.PROBLEM_JSON, schema = @Schema(implementation = Problem.class)))
    @APIResponse(responseCode = "403", description = "Signed in without the admin role", content = @Content(
            mediaType = ProblemExceptionMappers.PROBLEM_JSON, schema = @Schema(implementation = Problem.class)))
    public Stats get() {
        return new Stats(accountCounts.accounts(), accountCounts.enabledAccounts(), noteCounts.notes(),
                noteCounts.tags());
    }
}
