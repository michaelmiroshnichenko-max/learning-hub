package dev.learninghub.note;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.TestUser.CAROL;
import static dev.learninghub.TestUser.ERIN;
import static dev.learninghub.note.NoteApi.PROBLEM_JSON;
import static dev.learninghub.note.NoteApi.assertSameAsUnknownId;
import static dev.learninghub.note.NoteApi.delete;
import static dev.learninghub.note.NoteApi.get;
import static dev.learninghub.note.NoteApi.note;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.post;
import static dev.learninghub.note.NoteApi.put;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * S3c access matrix for /api/notes. bob owns the data, carol is another user, alice has user and admin, erin has
 * admin only. Cells already covered elsewhere are not repeated: another user's GET by id and anonymous GET/POST
 * (NotePrivacyTest), anonymous requests on fixed ids (ApiAuthenticationTest), list of a user-only caller
 * (NotePrivacyTest), tag filter as alice (NoteTagFilterTest), ownerId of another account in POST (NotePrivacyTest)
 * and PUT (NoteUpdateTest).
 */
@QuarkusTest
@Tag("FR-9")
class NoteAccessTest {

    private static final long UNKNOWN_ID = Long.MAX_VALUE;

    @Inject
    DataSource dataSource;

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    // FR-9
    @Test
    void aliceCannotGetBobsNote() {
        BobsNote bobs = bobCreatesNote();

        ALICE.signIn();
        Response foreign = get(bobs.id());

        assertSameAsUnknownId(foreign, get(UNKNOWN_ID));
        assertFalse(foreign.asString().contains(bobs.title()));
        bobs.assertUnchanged();
    }

    // FR-9
    @Test
    void carolCannotUpdateBobsNote() {
        assertCannotUpdateBobsNote(CAROL);
    }

    // FR-9 (NoteUpdateTest checks status and type only; this also compares the body with an unknown id)
    @Test
    void aliceCannotUpdateBobsNote() {
        assertCannotUpdateBobsNote(ALICE);
    }

    // FR-9
    @Test
    @Disabled("S4a: DELETE /api/notes/{id} is not implemented yet")
    void carolCannotDeleteBobsNote() {
        assertCannotDeleteBobsNote(CAROL);
    }

    // FR-9
    @Test
    @Disabled("S4a: DELETE /api/notes/{id} is not implemented yet")
    void aliceCannotDeleteBobsNote() {
        assertCannotDeleteBobsNote(ALICE);
    }

    // FR-1, FR-9
    @Test
    void anonymousCannotUpdateBobsNote() {
        BobsNote bobs = bobCreatesNote();

        TestUser.signOut();
        put(bobs.id(), note("Hijacked", "body", null)).then().statusCode(401).contentType(PROBLEM_JSON);

        bobs.assertUnchanged();
    }

    // FR-1, FR-9
    @Test
    @Disabled("S4a: DELETE /api/notes/{id} is not implemented yet")
    void anonymousCannotDeleteBobsNote() {
        BobsNote bobs = bobCreatesNote();

        TestUser.signOut();
        delete("/api/notes/" + bobs.id()).then().statusCode(401).contentType(PROBLEM_JSON);

        bobs.assertUnchanged();
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotGetBobsNote() {
        BobsNote bobs = bobCreatesNote();

        ERIN.signIn();
        Response response = get(bobs.id());

        assertForbidden(response);
        assertFalse(response.asString().contains(bobs.title()));
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotUpdateBobsNote() {
        BobsNote bobs = bobCreatesNote();

        ERIN.signIn();
        assertForbidden(put(bobs.id(), note("Hijacked", "body", null)));

        bobs.assertUnchanged();
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    @Disabled("S4a: DELETE /api/notes/{id} is not implemented yet")
    void adminOnlyCannotDeleteBobsNote() {
        BobsNote bobs = bobCreatesNote();

        ERIN.signIn();
        assertForbidden(delete("/api/notes/" + bobs.id()));

        bobs.assertUnchanged();
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotListNotes() {
        BobsNote bobs = bobCreatesNote();

        ERIN.signIn();
        Response response = given().when().get("/api/notes");

        assertForbidden(response);
        assertFalse(response.asString().contains(bobs.title()));
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotCreateNote() {
        long notesBefore = countNotes();

        ERIN.signIn();
        assertForbidden(post(note("Admin note", "body", null)));

        assertEquals(notesBefore, countNotes());
        assertEquals(0, TestDb.queryLong(dataSource, "SELECT count(*) FROM note WHERE owner_id = ?",
                UUID.fromString(ERIN.id())));
    }

    // FR-9: a caller with both roles still sees only her own notes, and totalItems counts only hers
    @Test
    void aliceCannotListBobsNotes() {
        BobsNote bobs = bobCreatesNote();

        ALICE.signIn();
        JsonPath page = given().queryParam("size", 100).when().get("/api/notes")
                .then().statusCode(200).extract().jsonPath();

        assertEquals(TestDb.queryLong(dataSource, "SELECT count(*) FROM note WHERE owner_id = ?",
                UUID.fromString(ALICE.id())), page.getLong("totalItems"));
        List<Long> ids = page.getList("items.id", Long.class);
        assertFalse(ids.contains(bobs.id()));
        for (long id : ids) {
            assertEquals(Optional.of(ALICE.id()), TestDb.noteOwner(dataSource, id));
        }
    }

    // FR-7, FR-9
    @Test
    @Tag("FR-7")
    void carolCannotFilterByBobsTag() {
        BobsNote bobs = bobCreatesNote();

        CAROL.signIn();
        given().queryParam("tag", bobs.tag()).when().get("/api/notes")
                .then()
                .statusCode(200)
                .body("items", empty())
                .body("totalItems", equalTo(0))
                .body("totalPages", equalTo(0))
                .body(not(containsString(bobs.title())));
    }

    // FR-9: ownerId is rejected even when it names the caller's own account
    @Test
    void bobCannotCreateNoteWithOwnOwnerId() {
        BOB.signIn();
        Map<String, Object> body = note("Own owner", "body", null);
        body.put("ownerId", BOB.id());
        long notesBefore = countNotes();

        assertOwnerIdRejected(post(body));

        assertEquals(notesBefore, countNotes());
    }

    // FR-9: ownerId is rejected even when it names the caller's own account
    @Test
    void bobCannotUpdateNoteWithOwnOwnerId() {
        BobsNote bobs = bobCreatesNote();
        Map<String, Object> body = note("Changed", "changed body", 2);
        body.put("ownerId", BOB.id());

        BOB.signIn();
        assertOwnerIdRejected(put(bobs.id(), body));

        bobs.assertUnchanged();
    }

    private void assertCannotUpdateBobsNote(TestUser caller) {
        BobsNote bobs = bobCreatesNote();
        Map<String, Object> body = noteWithTags("Hijacked", uniqueTag("hijack"));

        caller.signIn();
        Response foreign = put(bobs.id(), body);

        assertSameAsUnknownId(foreign, put(UNKNOWN_ID, body));
        bobs.assertUnchanged();
    }

    private void assertCannotDeleteBobsNote(TestUser caller) {
        BobsNote bobs = bobCreatesNote();

        caller.signIn();
        Response foreign = delete("/api/notes/" + bobs.id());

        assertSameAsUnknownId(foreign, delete("/api/notes/" + UNKNOWN_ID));
        bobs.assertUnchanged();
    }

    private static void assertForbidden(Response response) {
        response.then().statusCode(403).contentType(PROBLEM_JSON).body("status", equalTo(403));
    }

    private static void assertOwnerIdRejected(Response response) {
        response.then()
                .statusCode(422)
                .contentType(PROBLEM_JSON)
                .body("errors", hasSize(1))
                .body("errors[0].field", equalTo("ownerId"));
    }

    private long countNotes() {
        return TestDb.queryLong(dataSource, "SELECT count(*) FROM note");
    }

    /** bob creates a tagged note through the API; {@code snapshot} is his own view of it right after creation. */
    private BobsNote bobCreatesNote() {
        BOB.signIn();
        String title = "bob-secret-" + UUID.randomUUID();
        String tag = uniqueTag("bob");
        long id = NoteApi.createId(noteWithTags(title, tag));
        Map<String, Object> snapshot = get(id).then().statusCode(200).extract().jsonPath().getMap("$");
        TestUser.signOut();
        return new BobsNote(id, title, tag, snapshot);
    }

    private record BobsNote(long id, String title, String tag, Map<String, Object> snapshot) {

        /** Signs in as bob: the note is still there and every field, including tags and updatedAt, is unchanged. */
        void assertUnchanged() {
            BOB.signIn();
            assertEquals(snapshot, get(id).then().statusCode(200).extract().jsonPath().getMap("$"));
            TestUser.signOut();
        }
    }
}
