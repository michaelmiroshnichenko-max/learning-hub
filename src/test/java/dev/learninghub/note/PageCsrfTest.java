package dev.learninghub.note;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.note.NoteApi.createId;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.PageCsrf;
import dev.learninghub.TestBrowser;
import dev.learninghub.TestUser;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.net.URL;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlButton;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * CSRF protection of the pages (quarkus-rest-csrf, double submit cookie): every state-changing page request needs
 * the token from the {@code csrf-token} cookie in the {@code X-CSRF-TOKEN} header (htmx) or the {@code csrf-token}
 * form field (plain forms). The bearer API under {@code /api} is not affected.
 */
@QuarkusTest
@Tag("FR-9")
class PageCsrfTest {

    @TestHTTPResource("/notes/new")
    URL newNote;

    @BeforeEach
    void signIn() {
        ALICE.signIn();
    }

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Test
    void fr9_pagesCarryTheTokenForHtmxAndPlainFormsAndSetAnHttpOnlyCookie() {
        given().accept(ContentType.HTML).when().get("/notes/new")
                .then().statusCode(200)
                .cookie(PageCsrf.COOKIE)
                .header("Set-Cookie", containsStringIgnoringCase("HttpOnly"))
                .body(containsString("<body hx-headers='{\"X-CSRF-TOKEN\":\""))
                .body(containsString("<input type=\"hidden\" name=\"csrf-token\" value=\""));
    }

    @Test
    void fr9_uiPostWithoutTokenIsRejectedAndCreatesNothing() {
        String tag = uniqueTag("nocsrf");

        noteForm(tag).when().post("/notes").then().statusCode(400);

        assertNoNoteWith(tag);
    }

    @Test
    void fr9_uiPostWithTheCookieButWithoutTheTokenIsRejected() {
        String tag = uniqueTag("cookieonly");
        PageCsrf csrf = PageCsrf.of("/notes/new");

        noteForm(tag).cookie(PageCsrf.COOKIE, csrf.cookie()).header("HX-Request", "true")
                .when().post("/notes").then().statusCode(400);

        assertNoNoteWith(tag);
    }

    @Test
    void fr9_uiPostWithAWrongTokenIsRejected() {
        String tag = uniqueTag("wrong");
        PageCsrf forged = new PageCsrf(PageCsrf.of("/notes/new").cookie(), "AAAAAAAAAAAAAAAAAAAAAA");

        forged.header(noteForm(tag)).when().post("/notes").then().statusCode(400);
        noteForm(tag).cookie(PageCsrf.COOKIE, forged.cookie()).formParam(PageCsrf.FIELD, forged.token())
                .when().post("/notes").then().statusCode(400);

        assertNoNoteWith(tag);
    }

    @Test
    void fr9_htmxPostWithTheTokenHeaderPasses() {
        String tag = uniqueTag("htmxcsrf");

        PageCsrf.of("/notes/new").header(noteForm(tag)).header("HX-Request", "true")
                .when().post("/notes")
                .then().statusCode(204);

        given().accept(ContentType.JSON).queryParam("tag", tag).when().get("/api/notes")
                .then().body("totalItems", equalTo(1));
    }

    @Test
    void fr9_plainFormPostWithTheTokenFieldPasses() {
        String tag = uniqueTag("formcsrf");
        PageCsrf csrf = PageCsrf.of("/notes/new");

        noteForm(tag).cookie(PageCsrf.COOKIE, csrf.cookie()).formParam(PageCsrf.FIELD, csrf.token())
                .when().post("/notes")
                .then().statusCode(303);

        given().accept(ContentType.JSON).queryParam("tag", tag).when().get("/api/notes")
                .then().body("totalItems", equalTo(1));
    }

    @Test
    void fr9_statusChangeWithoutTokenIsRejectedAndChangesNothing() {
        long id = createId(noteWithTags("Status csrf", uniqueTag("st")));

        given().accept(ContentType.HTML).redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("status", "LEARNED")
                .when().post("/notes/" + id + "/status")
                .then().statusCode(400);

        NoteApi.get(id).then().body("status", equalTo("NEW"));
    }

    /** A cross-site form may post text/plain, which the filter does not read; the page endpoints refuse it. */
    @Test
    void fr9_crossSiteTextPlainPostIsRefused() {
        String tag = uniqueTag("plain");

        given().accept(ContentType.HTML).contentType(ContentType.TEXT)
                .body("title=Forged&tags=" + tag + "&body=forged")
                .when().post("/notes")
                .then().statusCode(415);

        assertNoNoteWith(tag);
    }

    @Test
    void fr9_bearerApiNeedsNoCsrfToken() {
        long id = NoteApi.createId(NoteApi.validNote());
        NoteApi.put(id, NoteApi.note("Put without csrf", "body", null)).then().statusCode(200);
        NoteApi.patchStatus(id, "LEARNING").then().statusCode(200);
        NoteApi.get(id).then().body("title", equalTo("Put without csrf")).body("status", equalTo("LEARNING"));
    }

    @Test
    void fr9_browserPlainFormCreatesANote() throws Exception {
        TestUser.signOut();
        try (WebClient browser = TestBrowser.open()) {
            HtmlPage form = (HtmlPage) TestBrowser.signIn(browser, newNote, "alice", "alice");
            HtmlForm noteForm = form.getHtmlElementById("note-form");
            noteForm.getInputByName("title").setValue("Browser csrf note");
            noteForm.getTextAreaByName("body").setText("Body");

            Page saved = noteForm.<HtmlButton>getFirstByXPath(".//button[@type='submit']").click();

            assertEquals(200, saved.getWebResponse().getStatusCode());
            assertTrue(saved.getUrl().getPath().matches("/notes/\\d+"), saved.getUrl().toString());
            assertTrue(saved.getWebResponse().getContentAsString().contains("Browser csrf note"));
        }
    }

    private static RequestSpecification noteForm(String tag) {
        return given().accept(ContentType.HTML).redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("title", "Csrf " + tag)
                .formParam("courseWeek", "")
                .formParam("tags", tag)
                .formParam("body", "body");
    }

    private static void assertNoNoteWith(String tag) {
        given().accept(ContentType.JSON).queryParam("tag", tag).when().get("/api/notes")
                .then().body("totalItems", equalTo(0));
    }
}
