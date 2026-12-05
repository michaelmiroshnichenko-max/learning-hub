package dev.learninghub.note;

import dev.learninghub.shared.CurrentUser;
import dev.learninghub.shared.problem.Problem;
import dev.learninghub.shared.problem.ProblemExceptionMappers;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

/** Learning summary (FR-11). Week progress (FR-8, S8) will live under {@code /api/progress/weeks}. */
@Path("/api/progress")
// Fully qualified because the Tag entity lives in this package.
@org.eclipse.microprofile.openapi.annotations.tags.Tag(name = "Progress")
@RolesAllowed("user")
@Produces(MediaType.APPLICATION_JSON)
public class LearningProgressResource {

    private final NoteService noteService;
    private final CurrentUser currentUser;

    public LearningProgressResource(NoteService noteService, CurrentUser currentUser) {
        this.noteService = noteService;
        this.currentUser = currentUser;
    }

    @GET
    @Operation(summary = "Count own notes per learning status with the learned percentage (FR-11, FR-9)")
    @APIResponse(responseCode = "200",
            description = "Counts for NEW, LEARNING and LEARNED (zeros included), total and learnedPercent rounded down",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = LearningProgress.class)))
    @APIResponse(responseCode = "401", description = "Not signed in", content = @Content(
            mediaType = ProblemExceptionMappers.PROBLEM_JSON, schema = @Schema(implementation = Problem.class)))
    @APIResponse(responseCode = "403", description = "Signed in without the user role", content = @Content(
            mediaType = ProblemExceptionMappers.PROBLEM_JSON, schema = @Schema(implementation = Problem.class)))
    public LearningProgress get(
            @QueryParam("tag")
            @Parameter(description = "Only notes with this tag; case is ignored. An unknown tag or another user's "
                    + "tag gives all zeros (FR-9)")
            String tag) {
        return noteService.progress(currentUser.id(), tag);
    }
}
