package dev.learninghub.note;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.note.NoteApi.createId;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.patchStatus;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.PageCsrf;
import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Server-rendered note pages (S4H, ADR 0002). Requests use real bearer tokens; the hybrid tenant accepts them. */
@QuarkusTest
class NotePageResourceTest {

    private static final String HTMX_SCRIPT = "/_static/htmx.org/2.0.11/dist/htmx.min.js";

    @BeforeEach
    void signIn() {
        ALICE.signIn();
    }

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    // ---- list (GET /notes) ----

    @Test
    @Tag("FR-6")
    void fr6_rootRedirectsToNotes() {
        html().redirects().follow(false).when().get("/")
                .then().statusCode(303)
                .header("Location", endsWith("/notes"));
    }

    @Test
    @Tag("FR-6")
    void fr6_listIsAFullPageWithLayoutHtmxAndOwnNotes() {
        String tag = uniqueTag("list");
        long id = createId(noteWithTags("Quarkus <Dev> Services", tag));

        String page = html().queryParam("tag", tag).when().get("/notes")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .header("Vary", containsString("HX-Request"))
                .body(startsWith("<!DOCTYPE html>"))
                .body(containsString("<script src=\"" + HTMX_SCRIPT + "\""))
                .body(containsString("name=\"htmx-config\""))
                .body(containsString("href=\"/static/app.css\""))
                .body(containsString("alice (Learner)"))
                .body(containsString("href=\"/notes/new\""))
                .body(containsString("id=\"summary\""))
                .body(containsString("id=\"filters\""))
                .body(containsString("id=\"results\""))
                .extract().asString();

        assertEquals(1, count(page, "class=\"note-row\""));
        assertContains(page, "href=\"/notes/" + id + "?tag=" + tag + "\"");
        assertContains(page, "Quarkus &lt;Dev&gt; Services");
        assertContains(page, "class=\"badge NEW\"");
    }

    @Test
    @Tag("FR-6")
    void fr6_htmxRequestGetsOnlyTheResultsFragmentWithSummaryOutOfBand() {
        String tag = uniqueTag("frag");
        createId(noteWithTags("Fragment note", tag));

        String fragment = html().header("HX-Request", "true").queryParam("tag", tag).when().get("/notes")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .header("Vary", containsString("HX-Request"))
                .body(not(containsString("<html")))
                .body(not(containsString("id=\"filters\"")))
                .body(containsString("id=\"summary\" hx-swap-oob=\"true\""))
                .extract().asString();

        assertEquals(1, count(fragment, "class=\"note-row\""));
    }

    @Test
    @Tag("FR-6")
    void fr6_historyRestoreGetsTheFullPage() {
        html().header("HX-Request", "true").header("HX-History-Restore-Request", "true")
                .when().get("/notes")
                .then().statusCode(200)
                .body(startsWith("<!DOCTYPE html>"))
                .body(containsString("id=\"filters\""));
    }

    @Test
    @Tag("FR-6")
    void fr6_userWithoutNotesSeesNoNotesYet() {
        String token = freshUserToken();
        TestUser.signOut();

        given().accept(ContentType.HTML).auth().oauth2(token).when().get("/notes")
                .then().statusCode(200)
                .body(containsString("No notes yet"))
                .body(not(containsString("No notes found")))
                .body(not(containsString("class=\"note-row\"")));
    }

    @Test
    @Tag("FR-6")
    void fr6_filtersThatMatchNothingShowNoNotesFoundAndClearFilters() {
        createId(noteWithTags("Some note", uniqueTag("some")));

        html().queryParam("tag", uniqueTag("nothing")).when().get("/notes")
                .then().statusCode(200)
                .body(containsString("No notes found"))
                .body(containsString("<a class=\"button\" href=\"/notes\">Clear filters</a>"))
                .body(not(containsString("No notes yet")));
    }

    @Test
    @Tag("FR-6")
    void fr6_pagerShowsTwentyPerPageAndKeepsFilters() {
        String tag = uniqueTag("pager");
        for (int i = 0; i < 21; i++) {
            createId(noteWithTags("Pager " + i, tag));
        }

        String first = html().queryParam("tag", tag).when().get("/notes").then().statusCode(200).extract().asString();
        assertEquals(20, count(first, "class=\"note-row\""));
        assertContains(first, "Page 1 of 2 · 21 notes");
        assertContains(first, "href=\"/notes?tag=" + tag + "&amp;page=2\"");

        String second = html().queryParam("tag", tag).queryParam("page", 2).when().get("/notes")
                .then().statusCode(200).extract().asString();
        assertEquals(1, count(second, "class=\"note-row\""));
        assertContains(second, "Page 2 of 2 · 21 notes");
        assertContains(second, "href=\"/notes?tag=" + tag + "&amp;page=1\"");
    }

    @Test
    @Tag("FR-7")
    void fr7_allSelectedTagsMustMatchAndStayChecked() {
        String java = uniqueTag("java");
        String sql = uniqueTag("sql");
        long both = createId(noteWithTags("Both tags", java, sql));
        long onlyJava = createId(noteWithTags("Only java", java));

        String page = html().queryParam("tag", java).queryParam("tag", sql).when().get("/notes")
                .then().statusCode(200).extract().asString();

        assertContains(page, "href=\"/notes/" + both + "?");
        assertNotContains(page, "href=\"/notes/" + onlyJava + "?");
        assertContains(page, "name=\"tag\" value=\"" + java + "\" checked");
        assertContains(page, "name=\"tag\" value=\"" + sql + "\" checked");
    }

    @Test
    @Tag("FR-7")
    void fr7_statusFilterShowsOnlyThatStatusAndStaysSelected() {
        String tag = uniqueTag("status");
        long learned = createId(noteWithTags("Learned one", tag));
        long fresh = createId(noteWithTags("New one", tag));
        patchStatus(learned, "LEARNED").then().statusCode(200);

        String page = html().queryParam("tag", tag).queryParam("status", "LEARNED").when().get("/notes")
                .then().statusCode(200).extract().asString();

        assertContains(page, "href=\"/notes/" + learned + "?");
        assertNotContains(page, "href=\"/notes/" + fresh + "?");
        assertContains(page, "<option value=\"LEARNED\" selected>");
    }

    @Test
    @Tag("FR-7")
    void fr7_learningSummaryFollowsTheTagFilter() {
        String tag = uniqueTag("summary");
        long learned = createId(noteWithTags("S1", tag));
        createId(noteWithTags("S2", tag));
        createId(noteWithTags("S3", tag));
        createId(noteWithTags("S4", tag));
        patchStatus(learned, "LEARNED").then().statusCode(200);

        String page = html().queryParam("tag", tag).when().get("/notes").then().statusCode(200).extract().asString();

        assertContains(page, "id=\"count-NEW\">3<");
        assertContains(page, "id=\"count-LEARNING\">0<");
        assertContains(page, "id=\"count-LEARNED\">1<");
        assertContains(page, "4 notes · 25 % learned");
    }

    @Test
    @Tag("FR-9")
    void fr9_listShowsOnlyOwnNotesAndTags() {
        String tag = uniqueTag("shared");
        BOB.signIn();
        long bobs = createId(noteWithTags("Bob's secret", tag));
        String bobOnlyTag = uniqueTag("bobonly");
        createId(noteWithTags("Bob's other", bobOnlyTag));
        ALICE.signIn();
        long alices = createId(noteWithTags("Alice's note", tag));

        String page = html().queryParam("tag", tag).when().get("/notes").then().statusCode(200).extract().asString();

        assertContains(page, "href=\"/notes/" + alices + "?");
        assertNotContains(page, "href=\"/notes/" + bobs + "?");
        assertNotContains(page, "Bob&#39;s secret");
        assertNotContains(page, bobOnlyTag);
    }

    // ---- show (GET /notes/{id}) and status (POST /notes/{id}/status) ----

    @Test
    @Tag("FR-5")
    void fr5_showPageRendersMarkdownMetaTagsAndActions() {
        String tag = uniqueTag("show");
        Map<String, Object> json = NoteApi.note("OIDC code flow", "# Two ways\n\nUse *hybrid* and `bearer`.", 6);
        json.put("tags", List.of(tag));
        long id = createId(json);

        html().when().get("/notes/" + id)
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(startsWith("<!DOCTYPE html>"))
                .body(containsString("<h1 class=\"note-title\">OIDC code flow</h1>"))
                .body(containsString("Week 6 ·"))
                .body(containsString("<span class=\"tag\">" + tag + "</span>"))
                .body(containsString("<h1>Two ways</h1>"))
                .body(containsString("<em>hybrid</em>"))
                .body(containsString("<code>bearer</code>"))
                .body(containsString("href=\"/notes/" + id + "/edit\""))
                .body(containsString("<a href=\"/notes\">← Back to list</a>"));
    }

    @Test
    @Tag("FR-5")
    void fr5_scriptInBodyAndTitleIsRenderedEscaped() {
        long id = createId(NoteApi.note("<script>alert(1)</script>", "<script>alert(1)</script>", null));

        String page = html().when().get("/notes/" + id).then().statusCode(200).extract().asString();

        assertNotContains(page, "<script>alert(1)</script>");
        assertContains(page, "<h1 class=\"note-title\">&lt;script&gt;alert(1)&lt;/script&gt;</h1>");
        assertContains(page, "<article class=\"note-body\"><p>&lt;script&gt;alert(1)&lt;/script&gt;</p>");
    }

    @Test
    @Tag("FR-5")
    void fr5_backToListKeepsTheListFilters() {
        String tag = uniqueTag("back");
        long id = createId(noteWithTags("Back link", tag));

        html().queryParam("tag", tag).queryParam("status", "NEW").queryParam("page", 2)
                .when().get("/notes/" + id)
                .then().statusCode(200)
                .body(containsString("<a href=\"/notes?tag=" + tag + "&amp;status=NEW&amp;page=2\">← Back to list</a>"));
    }

    @Test
    @Tag("FR-9")
    void fr9_foreignAndUnknownNoteShowTheSameNotFoundPage() {
        BOB.signIn();
        long bobs = createId(noteWithTags("Bob's private note", uniqueTag("bob")));
        ALICE.signIn();
        // Same CSRF cookie for both requests, so both pages carry the same token.
        String csrfCookie = PageCsrf.of("/notes/new").cookie();

        Response foreign = html().cookie(PageCsrf.COOKIE, csrfCookie).when().get("/notes/" + bobs);
        Response unknown = html().cookie(PageCsrf.COOKIE, csrfCookie).when().get("/notes/" + Long.MAX_VALUE);

        foreign.then().statusCode(404).contentType(ContentType.HTML)
                .body(containsString("Note not found"))
                .body(not(containsString("Bob")));
        unknown.then().statusCode(404).contentType(ContentType.HTML);
        assertEquals(unknown.asString(), foreign.asString());
    }

    @Test
    @Tag("FR-11")
    void fr11_statusBlockOffersOnlyTheOtherTwoStatuses() {
        long id = createId(noteWithTags("Status buttons", uniqueTag("st")));

        html().when().get("/notes/" + id)
                .then().statusCode(200)
                .body(containsString("<section id=\"status\""))
                .body(containsString("<span class=\"badge NEW\">NEW</span>"))
                .body(containsString("hx-post=\"/notes/" + id + "/status\""))
                .body(containsString("name=\"status\" value=\"LEARNING\""))
                .body(containsString("name=\"status\" value=\"LEARNED\""))
                .body(not(containsString("name=\"status\" value=\"NEW\"")));
    }

    @Test
    @Tag("FR-11")
    void fr11_htmxStatusChangeReturnsTheStatusFragment() {
        long id = createId(noteWithTags("Status htmx", uniqueTag("st")));

        withCsrf().header("HX-Request", "true").contentType(ContentType.URLENC).formParam("status", "LEARNED")
                .when().post("/notes/" + id + "/status")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(startsWith("<section id=\"status\""))
                .body(not(containsString("<html")))
                .body(containsString("<span class=\"badge LEARNED\">LEARNED</span>"))
                .body(containsString("name=\"status\" value=\"NEW\""))
                .body(containsString("name=\"status\" value=\"LEARNING\""))
                .body(not(containsString("name=\"status\" value=\"LEARNED\"")));

        NoteApi.get(id).then().body("status", equalTo("LEARNED"));
    }

    @Test
    @Tag("FR-11")
    void fr11_plainFormStatusChangeRedirectsToTheNote() {
        long id = createId(noteWithTags("Status form", uniqueTag("st")));

        withCsrf().redirects().follow(false).contentType(ContentType.URLENC).formParam("status", "LEARNING")
                .when().post("/notes/" + id + "/status")
                .then().statusCode(303)
                .header("Location", endsWith("/notes/" + id));

        NoteApi.get(id).then().body("status", equalTo("LEARNING"));
    }

    @Test
    @Tag("FR-9")
    void fr9_foreignStatusChangeIsNotFoundAndChangesNothing() {
        long alices = createId(noteWithTags("Alice status", uniqueTag("st")));
        BOB.signIn();

        withCsrf().contentType(ContentType.URLENC).formParam("status", "LEARNED")
                .when().post("/notes/" + alices + "/status")
                .then().statusCode(404)
                .body(containsString("Note not found"));

        ALICE.signIn();
        NoteApi.get(alices).then().body("status", equalTo("NEW"));
    }

    // ---- form (GET /notes/new, /notes/{id}/edit; POST /notes, /notes/{id}) ----

    @Test
    @Tag("FR-3")
    void fr3_newFormHasEmptyFieldsAndTheDataPolicyNotice() {
        html().when().get("/notes/new")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(startsWith("<!DOCTYPE html>"))
                .body(containsString("<h1>New note</h1>"))
                .body(containsString("Store only fake data or your own public data. No work data."))
                .body(containsString("action=\"/notes\""))
                .body(containsString("hx-post=\"/notes\""))
                .body(containsString("name=\"title\" value=\"\""))
                .body(containsString("name=\"courseWeek\" value=\"\""))
                .body(containsString("name=\"tags\" value=\"\""))
                .body(containsString("name=\"body\""))
                .body(containsString("<a class=\"button\" href=\"/notes\">Cancel</a>"))
                .body(not(containsString("autofocus")));
    }

    @Test
    @Tag("FR-3")
    void fr3_plainFormCreateRedirectsToTheNewNote() {
        String tag = uniqueTag("Form");
        String location = form("Created in a form", "3", " " + tag + ", htmx ,", "Some *markdown*")
                .when().post("/notes")
                .then().statusCode(303)
                .extract().header("Location");

        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
        assertTrue(location.endsWith("/notes/" + id), location);
        NoteApi.get(id).then().statusCode(200)
                .body("title", equalTo("Created in a form"))
                .body("courseWeek", equalTo(3))
                .body("tags", equalTo(List.of(tag.toLowerCase(Locale.ROOT), "htmx")))
                .body("body", equalTo("Some *markdown*"));
    }

    @Test
    @Tag("FR-3")
    void fr3_htmxCreateReturns204WithHxRedirect() {
        String redirect = form("Created with htmx", "", "", "body").header("HX-Request", "true")
                .when().post("/notes")
                .then().statusCode(204)
                .extract().header("HX-Redirect");

        assertTrue(redirect.matches("/notes/\\d+"), redirect);
        long id = Long.parseLong(redirect.substring("/notes/".length()));
        NoteApi.get(id).then().body("title", equalTo("Created with htmx")).body("courseWeek", equalTo(null));
    }

    @Test
    @Tag("FR-3")
    void fr3_invalidPlainFormIsTheFullPageWith422ValuesKeptAndErrorsPerField() {
        String tag = uniqueTag("kept");

        String page = form("  ", "abc", tag, "Kept <body>")
                .when().post("/notes")
                .then().statusCode(422)
                .contentType(ContentType.HTML)
                .extract().asString();

        assertTrue(page.startsWith("<!DOCTYPE html>"), page);
        assertContains(page, "name=\"title\" value=\"  \"");
        assertContains(page, "name=\"courseWeek\" value=\"abc\"");
        assertContains(page, "name=\"tags\" value=\"" + tag + "\"");
        assertContains(page, ">Kept &lt;body&gt;</textarea>");
        assertContains(page, "<p class=\"error\" id=\"title-error\">must not be blank</p>");
        assertContains(page, "<p class=\"error\" id=\"courseWeek-error\">must be a whole number from 1 to 26</p>");
        assertNotContains(page, "id=\"tags-error\"");
        assertNotContains(page, "id=\"body-error\"");
        assertEquals(1, count(page, "autofocus"));
        assertTrue(Pattern.compile("<input [^>]*name=\"title\"[^>]*autofocus").matcher(page).find(), page);
        given().accept(ContentType.JSON).queryParam("tag", tag).when().get("/api/notes")
                .then().body("totalItems", equalTo(0));
    }

    @Test
    @Tag("FR-3")
    void fr3_invalidHtmxFormReturnsOnlyTheFieldsWith422AndFocusOnTheFirstError() {
        String page = form("Fine title", "27", "", "").header("HX-Request", "true")
                .when().post("/notes")
                .then().statusCode(422)
                .contentType(ContentType.HTML)
                .extract().asString();

        assertNotContains(page, "<html");
        assertNotContains(page, "<form");
        assertContains(page, "name=\"title\" value=\"Fine title\"");
        assertContains(page, "<p class=\"error\" id=\"courseWeek-error\">must be a whole number from 1 to 26</p>");
        assertContains(page, "<p class=\"error\" id=\"body-error\">must not be blank</p>");
        assertEquals(1, count(page, "autofocus"));
        assertTrue(Pattern.compile("<input [^>]*name=\"courseWeek\"[^>]*autofocus").matcher(page).find(), page);
    }

    @Test
    @Tag("FR-3")
    void fr3_formBodyUpToTheLimitIsSavedAndOneByteMoreIsAFieldError() {
        form("Big body", "", "", "a".repeat(102_400))
                .when().post("/notes")
                .then().statusCode(303);

        form("Too big body", "", "", "a".repeat(102_401))
                .when().post("/notes")
                .then().statusCode(422)
                .body(containsString("id=\"body-error\""));
    }

    @Test
    @Tag("FR-3")
    void fr3_editFormIsFilledAndSavingUpdatesTheNote() {
        Map<String, Object> json = NoteApi.note("Before edit", "Old body", 4);
        json.put("tags", List.of("beta", "alpha"));
        long id = createId(json);

        html().when().get("/notes/" + id + "/edit")
                .then().statusCode(200)
                .body(containsString("<h1>Edit note</h1>"))
                .body(containsString("action=\"/notes/" + id + "\""))
                .body(containsString("name=\"title\" value=\"Before edit\""))
                .body(containsString("name=\"courseWeek\" value=\"4\""))
                .body(containsString("name=\"tags\" value=\"alpha, beta\""))
                .body(containsString(">Old body</textarea>"))
                .body(containsString("<a class=\"button\" href=\"/notes/" + id + "\">Cancel</a>"));

        form("After edit", "", "gamma", "New body")
                .when().post("/notes/" + id)
                .then().statusCode(303)
                .header("Location", endsWith("/notes/" + id));

        NoteApi.get(id).then()
                .body("title", equalTo("After edit"))
                .body("courseWeek", equalTo(null))
                .body("tags", equalTo(List.of("gamma")))
                .body("body", equalTo("New body"));
    }

    @Test
    @Tag("FR-3")
    void fr3_htmxUpdateReturns204WithHxRedirectAndInvalidUpdateKeepsTheNote() {
        long id = createId(NoteApi.note("Htmx edit", "body", null));

        form("", "", "", "body").header("HX-Request", "true")
                .when().post("/notes/" + id)
                .then().statusCode(422)
                .body(containsString("id=\"title-error\""));
        NoteApi.get(id).then().body("title", equalTo("Htmx edit"));

        form("Htmx edited", "", "", "body").header("HX-Request", "true")
                .when().post("/notes/" + id)
                .then().statusCode(204)
                .header("HX-Redirect", equalTo("/notes/" + id));
        NoteApi.get(id).then().body("title", equalTo("Htmx edited"));
    }

    @Test
    @Tag("FR-9")
    void fr9_foreignNoteEditAndUpdateAreNotFoundAndChangeNothing() {
        long alices = createId(NoteApi.note("Alice only", "Alice body", null));
        BOB.signIn();

        html().when().get("/notes/" + alices + "/edit")
                .then().statusCode(404)
                .body(containsString("Note not found"))
                .body(not(containsString("Alice")));
        form("Bob was here", "", "", "Bob body")
                .when().post("/notes/" + alices)
                .then().statusCode(404)
                .body(containsString("Note not found"));

        ALICE.signIn();
        NoteApi.get(alices).then().body("title", equalTo("Alice only"));
    }

    // ---- helpers ----

    private static RequestSpecification form(String title, String courseWeek, String tags, String body) {
        return withCsrf().redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("title", title)
                .formParam("courseWeek", courseWeek)
                .formParam("tags", tags)
                .formParam("body", body);
    }

    private static RequestSpecification html() {
        return given().accept(ContentType.HTML);
    }

    /** A state-changing page request with the CSRF cookie and token header, as htmx sends it. */
    private static RequestSpecification withCsrf() {
        return PageCsrf.of("/notes/new").header(html());
    }

    private static int count(String text, String needle) {
        Matcher matcher = Pattern.compile(Pattern.quote(needle)).matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static void assertContains(String page, String expected) {
        if (!page.contains(expected)) {
            throw new AssertionError("Expected <" + expected + "> in:\n" + page);
        }
    }

    private static void assertNotContains(String page, String unexpected) {
        if (page.contains(unexpected)) {
            throw new AssertionError("Did not expect <" + unexpected + "> in:\n" + page);
        }
    }

    /** A new Keycloak user with an account and no notes; returns its access token. */
    private static String freshUserToken() {
        KeycloakTestClient keycloak = new KeycloakTestClient();
        String username = "fresh-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> user = Map.of(
                "username", username,
                "email", username + "@learning-hub.test",
                "firstName", username,
                "lastName", "Test",
                "enabled", true,
                "emailVerified", true,
                "credentials", List.of(Map.of("type", "password", "value", username, "temporary", false)));
        String location = given().auth().oauth2(keycloak.getAdminAccessToken())
                .contentType(ContentType.JSON).body(user)
                .when().post(keycloak.getAuthServerBaseUrl() + "/admin/realms/learning-hub/users")
                .then().statusCode(201)
                .extract().header("Location");
        String subject = location.substring(location.lastIndexOf('/') + 1);
        DataSource dataSource = Arc.container().select(DataSource.class).get();
        try {
            TestDb.execute(dataSource, "INSERT INTO account (id, login, subject) VALUES (?, ?, ?)",
                    UUID.randomUUID(), username, subject);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return keycloak.getAccessToken(username, username, TestUser.API_CLIENT, TestUser.API_CLIENT_SECRET);
    }
}
