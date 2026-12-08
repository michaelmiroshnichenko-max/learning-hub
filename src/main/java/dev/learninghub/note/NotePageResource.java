package dev.learninghub.note;

import dev.learninghub.shared.CurrentUser;
import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;
import io.quarkus.security.Authenticated;
import io.quarkus.security.UnauthorizedException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Server-rendered note pages (S4H, ADR 0002: Qute + htmx 2). Same services, owner filter and 404 rules as the JSON
 * API (FR-9, ADR 0006). An htmx request gets a fragment only when it is not a history restore; responses that can
 * be either set {@code Vary: HX-Request}.
 */
@Path("/")
@Produces(NotePageResource.HTML)
public class NotePageResource {

    static final String HTML = MediaType.TEXT_HTML + ";charset=UTF-8";
    static final int PAGE_SIZE = 20;
    private static final int UNPROCESSABLE_CONTENT = 422;

    @CheckedTemplate
    static class Templates {
        static native TemplateInstance list(String username, ListView view, boolean oob);

        static native TemplateInstance list$results(ListView view, boolean oob);

        static native TemplateInstance show(String username, NoteResponse note, ListFilter filter);

        static native TemplateInstance show$status(NoteResponse note);

        static native TemplateInstance notFound(String username);

        static native TemplateInstance form(String username, NoteForm form);

        static native TemplateInstance form$fields(NoteForm form);

        static native TemplateInstance noAccount(String username);
    }

    /** Learning summary of the notes that match the tag filter (FR-7, FR-11). */
    public record Summary(long newCount, long learningCount, long learnedCount, long total, int learnedPercent) {

        static Summary of(LearningProgress progress) {
            Map<LearningStatus, Long> counts = progress.counts();
            return new Summary(counts.get(LearningStatus.NEW), counts.get(LearningStatus.LEARNING),
                    counts.get(LearningStatus.LEARNED), progress.total(), progress.learnedPercent());
        }
    }

    /** One pager entry; a null number is a gap ("..."). */
    public record PagerItem(Integer number, boolean current) {
    }

    public record Pager(int current, long total, List<PagerItem> items) {

        static Pager of(int current, long total) {
            int last = (int) Math.min(total, Integer.MAX_VALUE);
            TreeSet<Integer> numbers = new TreeSet<>();
            if (last > 0) {
                numbers.add(1);
                numbers.add(last);
            }
            for (int number = Math.max(1, current - 2); number <= Math.min(last, current + 2); number++) {
                numbers.add(number);
            }
            List<PagerItem> items = new ArrayList<>();
            Integer previous = null;
            for (int number : numbers) {
                if (previous != null && number - previous > 1) {
                    items.add(new PagerItem(null, false));
                }
                items.add(new PagerItem(number, number == current));
                previous = number;
            }
            return new Pager(current, total, items);
        }

        public boolean hasPrevious() {
            return current > 1;
        }

        public boolean hasNext() {
            return current < total;
        }

        public int previous() {
            return current - 1;
        }

        public int next() {
            return current + 1;
        }
    }

    public record ListView(ListFilter filter, NotePage page, List<String> tags, Summary summary, Pager pager) {

        public List<LearningStatus> statuses() {
            return List.of(LearningStatus.values());
        }

        public boolean noNotesAtAll() {
            return page.totalItems() == 0 && filter.isEmpty();
        }

        public boolean noMatch() {
            return page.totalItems() == 0 && !filter.isEmpty();
        }
    }

    private final NoteService noteService;
    private final TagService tagService;
    private final CurrentUser currentUser;
    private final Validator validator;

    public NotePageResource(NoteService noteService, TagService tagService, CurrentUser currentUser,
                            Validator validator) {
        this.noteService = noteService;
        this.tagService = tagService;
        this.currentUser = currentUser;
        this.validator = validator;
    }

    @GET
    @Authenticated
    public Response root() {
        return Response.seeOther(URI.create("/notes")).build();
    }

    @GET
    @Path("notes")
    @RolesAllowed("user")
    public Response list(
            @BeanParam ListFilter filter,
            @HeaderParam("HX-Request") String hxRequest,
            @HeaderParam("HX-History-Restore-Request") String hxHistoryRestore) {
        UUID owner = currentUser.id();
        int page = filter.page();
        NotePage notes = noteService.list(owner, page - 1, PAGE_SIZE, filter.tags(), filter.status());
        LinkedHashSet<String> tags = new LinkedHashSet<>(filter.tags());
        tagService.list(owner).forEach(tag -> tags.add(tag.name()));
        ListView view = new ListView(filter, notes, List.copyOf(tags),
                Summary.of(noteService.progress(owner, filter.tags())), Pager.of(page, notes.totalPages()));
        TemplateInstance body = isFragmentRequest(hxRequest, hxHistoryRestore)
                ? Templates.list$results(view, true)
                : Templates.list(currentUser.username(), view, false);
        return Response.ok(body).header("Vary", "HX-Request").build();
    }

    @GET
    @Path("notes/{id: \\d+}")
    @RolesAllowed("user")
    public Response show(@PathParam("id") long id, @BeanParam ListFilter filter) {
        return noteService.find(id, currentUser.id())
                .map(note -> Response.ok(Templates.show(currentUser.username(), note, filter)).build())
                .orElseGet(this::notFound);
    }

    /** FR-11: htmx gets the status block, a plain form post is redirected to the note (POST-redirect-GET). */
    @POST
    @Path("notes/{id: \\d+}/status")
    @RolesAllowed("user")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response changeStatus(
            @PathParam("id") long id,
            @FormParam("status") String status,
            @HeaderParam("HX-Request") String hxRequest) {
        LearningStatus newStatus = LearningStatus.parse(status).orElseThrow(BadRequestException::new);
        return noteService.changeStatus(id, currentUser.id(), newStatus)
                .map(note -> "true".equals(hxRequest)
                        ? Response.ok(Templates.show$status(note)).build()
                        : Response.seeOther(URI.create("/notes/" + id)).build())
                .orElseGet(this::notFound);
    }

    @GET
    @Path("notes/new")
    @RolesAllowed("user")
    public TemplateInstance newForm() {
        return Templates.form(currentUser.username(), NoteForm.of(null, "", "", "", ""));
    }

    @GET
    @Path("notes/{id: \\d+}/edit")
    @RolesAllowed("user")
    public Response editForm(@PathParam("id") long id) {
        return noteService.find(id, currentUser.id())
                .map(note -> Response.ok(Templates.form(currentUser.username(), NoteForm.of(note))).build())
                .orElseGet(this::notFound);
    }

    /** FR-3: 303 or, for htmx, 204 + {@code HX-Redirect} to the new note; invalid input gives 422 with the form. */
    @POST
    @Path("notes")
    @RolesAllowed("user")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response create(
            @FormParam("title") String title,
            @FormParam("courseWeek") String courseWeek,
            @FormParam("tags") String tags,
            @FormParam("body") String body,
            @HeaderParam("HX-Request") String hxRequest) {
        NoteForm form = NoteForm.of(null, title, courseWeek, tags, body);
        return save(form, hxRequest, request -> Optional.of(noteService.create(currentUser.id(), request)));
    }

    @POST
    @Path("notes/{id: \\d+}")
    @RolesAllowed("user")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response update(
            @PathParam("id") long id,
            @FormParam("title") String title,
            @FormParam("courseWeek") String courseWeek,
            @FormParam("tags") String tags,
            @FormParam("body") String body,
            @HeaderParam("HX-Request") String hxRequest) {
        NoteForm form = NoteForm.of(id, title, courseWeek, tags, body);
        return save(form, hxRequest, request -> noteService.update(id, currentUser.id(), request));
    }

    private Response save(NoteForm form, String hxRequest, Function<NoteRequest, Optional<NoteResponse>> action) {
        NoteRequest request = form.toRequest();
        NoteForm checked = form.validate(validator.validate(request));
        boolean htmx = "true".equals(hxRequest);
        if (checked.hasErrors()) {
            TemplateInstance body = htmx
                    ? Templates.form$fields(checked)
                    : Templates.form(currentUser.username(), checked);
            return Response.status(UNPROCESSABLE_CONTENT).entity(body).type(HTML).build();
        }
        return action.apply(request)
                .map(note -> {
                    String location = "/notes/" + note.id();
                    return htmx
                            ? Response.noContent().header("HX-Redirect", location).build()
                            : Response.seeOther(URI.create(location)).build();
                })
                .orElseGet(this::notFound);
    }

    /** The same page for an unknown and a foreign note, so ids of other users are not revealed (FR-9). */
    private Response notFound() {
        return Response.status(Response.Status.NOT_FOUND)
                .entity(Templates.notFound(currentUser.username()))
                .type(HTML)
                .build();
    }

    private static boolean isFragmentRequest(String hxRequest, String hxHistoryRestore) {
        return "true".equals(hxRequest) && !"true".equals(hxHistoryRestore);
    }

    /**
     * Signed in with a valid token but without an account (ADR 0008: never auto-created). An HTML 401 instead of
     * the problem+json and the code-flow challenge, which would send the browser back to Keycloak in a loop.
     */
    @ServerExceptionMapper
    public Response noAccount(UnauthorizedException e) {
        return Response.status(Response.Status.UNAUTHORIZED).entity(Templates.noAccount(null)).type(HTML).build();
    }
}
