package dev.learninghub.note;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.note.NoteApi.PROBLEM_JSON;
import static dev.learninghub.note.NoteApi.get;
import static dev.learninghub.note.NoteApi.post;
import static dev.learninghub.note.NoteApi.validNote;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** S1.10: other owners' notes behave exactly like unknown ids. */
@QuarkusTest
@Tag("FR-9")
class NotePrivacyTest {

    @Inject
    DataSource dataSource;

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Test
    void fr9_otherOwnersNoteReturns404ProblemWithoutItsContent() {
        BOB.signIn();
        String secretTitle = "secret-" + UUID.randomUUID();
        long notOwned = TestDb.insertNote(dataSource, ALICE.id(), secretTitle);

        Response response = get(notOwned);

        response.then()
                .statusCode(404)
                .contentType(PROBLEM_JSON)
                .body("type", equalTo("/problems/not-found"))
                .body("status", equalTo(404))
                .body("instance", equalTo("/api/notes/" + notOwned));
        assertThat(response.asString(), not(containsString(secretTitle)));
    }

    @Test
    void fr9_otherOwnersNoteAndUnknownIdGiveTheSameProblem() {
        BOB.signIn();
        long notOwned = TestDb.insertNote(dataSource, ALICE.id(), "A's note");
        long unknown = Long.MAX_VALUE;

        JsonPath forNotOwned = get(notOwned).then().statusCode(404).extract().jsonPath();
        JsonPath forUnknown = get(unknown).then().statusCode(404).extract().jsonPath();

        Map<String, Object> notOwnedBody = new HashMap<>(forNotOwned.getMap("$"));
        Map<String, Object> unknownBody = new HashMap<>(forUnknown.getMap("$"));
        notOwnedBody.remove("instance");
        unknownBody.remove("instance");
        assertEquals(unknownBody, notOwnedBody);
    }

    @Test
    void fr9_nonNumericIdReturns404Problem() {
        ALICE.signIn();
        given().when().get("/api/notes/abc")
                .then()
                .statusCode(404)
                .contentType(PROBLEM_JSON)
                .body("type", equalTo("/problems/not-found"));
    }

    @Test
    @Tag("FR-1")
    void fr1_fr9_noteCreatedByBIsOwnedByBsAccountIdNotBySubject() {
        BOB.signIn();
        long id = NoteApi.createId(validNote());

        assertEquals(Optional.of(BOB.id()), TestDb.noteOwner(dataSource, id));
        assertNotEquals(BOB.subject(), BOB.id());
    }

    /** S3c: a client-supplied owner is rejected, not ignored, and nothing is stored. FR-9 */
    @Test
    void fr9_ownerIdOfAnotherAccountInBodyIsRejectedWith422() {
        BOB.signIn();
        Map<String, Object> body = validNote();
        body.put("ownerId", ALICE.id());
        long notesBefore = TestDb.queryLong(dataSource, "SELECT count(*) FROM note");

        post(body).then()
                .statusCode(422)
                .contentType(PROBLEM_JSON)
                .body("errors", hasSize(1))
                .body("errors[0].field", equalTo("ownerId"));

        assertEquals(notesBefore, TestDb.queryLong(dataSource, "SELECT count(*) FROM note"));
    }

    @Test
    void fr9_listReturnsOnlyOwnNotesAndCountsOnlyThem() {
        TestDb.insertNote(dataSource, ALICE.id(), "A's note in B's list?");
        BOB.signIn();
        long own = NoteApi.createId(validNote());
        long bobsNotes = TestDb.queryLong(dataSource, "SELECT count(*) FROM note WHERE owner_id = ?",
                UUID.fromString(BOB.id()));

        JsonPath page = given().queryParam("size", 100).when().get("/api/notes")
                .then().statusCode(200).extract().jsonPath();

        assertEquals(bobsNotes, page.getLong("totalItems"));
        List<Long> ids = page.getList("items.id", Long.class);
        assertTrue(ids.contains(own));
        Long[] params = ids.toArray(Long[]::new);
        String placeholders = String.join(",", Collections.nCopies(params.length, "?"));
        assertEquals(0, TestDb.queryLong(dataSource,
                "SELECT count(*) FROM note WHERE owner_id <> ? AND id IN (" + placeholders + ")",
                concat(UUID.fromString(BOB.id()), params)));
    }

    private static Object[] concat(Object first, Object[] rest) {
        Object[] all = new Object[rest.length + 1];
        all[0] = first;
        System.arraycopy(rest, 0, all, 1, rest.length);
        return all;
    }

    @Test
    void fr9_anonymousCreateIsRejectedWith401() {
        post(validNote()).then()
                .statusCode(401)
                .contentType(PROBLEM_JSON);
    }

    @Test
    void fr9_anonymousGetIsRejectedWith401() {
        long id = TestDb.insertNote(dataSource, ALICE.id(), "A's note");

        get(id).then()
                .statusCode(401)
                .contentType(PROBLEM_JSON);
    }
}
