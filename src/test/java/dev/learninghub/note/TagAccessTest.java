package dev.learninghub.note;

import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.TestUser.CAROL;
import static dev.learninghub.TestUser.ERIN;
import static dev.learninghub.note.NoteApi.PROBLEM_JSON;
import static dev.learninghub.note.NoteApi.assertSameAsUnknownId;
import static dev.learninghub.note.NoteApi.create;
import static dev.learninghub.note.NoteApi.delete;
import static dev.learninghub.note.NoteApi.get;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * S3c access matrix for /api/tags and tags by name. bob owns the data, carol is another user, erin has admin only.
 * Cells already covered elsewhere are not repeated: tag list of another user (TagPrivacyTest), anonymous requests
 * (ApiAuthenticationTest).
 */
@QuarkusTest
@Tag("FR-9")
class TagAccessTest {

    private static final long UNKNOWN_ID = Long.MAX_VALUE;

    @Inject
    DataSource dataSource;

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    // FR-4, FR-9 (TagResourceTest compares type and title only and does not check the links)
    @Test
    @Tag("FR-4")
    void carolCannotDeleteBobsTag() {
        BobsTag bobs = bobCreatesTaggedNote();

        CAROL.signIn();
        Response foreign = delete("/api/tags/" + bobs.tagId());

        assertSameAsUnknownId(foreign, delete("/api/tags/" + UNKNOWN_ID));
        assertEquals(1, TestDb.countTagLinks(dataSource, bobs.tagId()));
        bobs.assertUnchanged();
    }

    // FR-4, FR-9: a tag name equal to bob's gives carol her own tag; bob's tag and its note stay as they were
    @Test
    @Tag("FR-4")
    void carolCannotAttachNoteToBobsTag() {
        BobsTag bobs = bobCreatesTaggedNote();

        CAROL.signIn();
        long carolsNote = create(noteWithTags("Carol's note", bobs.name())).then()
                .body("tags", contains(bobs.name()))
                .extract().jsonPath().getLong("id");
        long carolsTagId = given().when().get("/api/tags").then().statusCode(200)
                .extract().jsonPath().getLong("find { it.name == '" + bobs.name() + "' }.id");

        assertNotEquals(bobs.tagId(), carolsTagId);
        assertEquals(Optional.of(CAROL.id()), TestDb.noteOwner(dataSource, carolsNote));
        assertEquals(1, TestDb.countTags(dataSource, CAROL.id(), bobs.name()));
        assertEquals(1, TestDb.queryLong(dataSource,
                "SELECT count(*) FROM note_tag WHERE note_id = ? AND tag_id = ?", carolsNote, carolsTagId));
        bobs.assertUnchanged();
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotListTags() {
        BobsTag bobs = bobCreatesTaggedNote();

        ERIN.signIn();
        Response response = given().when().get("/api/tags");

        response.then().statusCode(403).contentType(PROBLEM_JSON).body("status", equalTo(403));
        assertFalse(response.asString().contains(bobs.name()));
    }

    // FR-2, FR-9
    @Test
    @Tag("FR-2")
    void adminOnlyCannotDeleteBobsTag() {
        BobsTag bobs = bobCreatesTaggedNote();

        ERIN.signIn();
        delete("/api/tags/" + bobs.tagId()).then()
                .statusCode(403).contentType(PROBLEM_JSON).body("status", equalTo(403));

        assertEquals(1, TestDb.countTagLinks(dataSource, bobs.tagId()));
        bobs.assertUnchanged();
    }

    /** bob creates a note with one new tag through the API and remembers his own view of both. */
    private BobsTag bobCreatesTaggedNote() {
        BOB.signIn();
        String name = uniqueTag("bob");
        long noteId = NoteApi.createId(noteWithTags("bob-secret-" + UUID.randomUUID(), name));
        long tagId = given().when().get("/api/tags").then().statusCode(200)
                .extract().jsonPath().getLong("find { it.name == '" + name + "' }.id");
        Map<String, Object> note = get(noteId).then().statusCode(200).extract().jsonPath().getMap("$");
        TestUser.signOut();
        return new BobsTag(tagId, name, noteId, note);
    }

    private record BobsTag(long tagId, String name, long noteId, Map<String, Object> note) {

        /** Signs in as bob: the tag is still his, still linked once, and his note is unchanged. */
        void assertUnchanged() {
            BOB.signIn();
            given().when().get("/api/tags").then().statusCode(200)
                    .body("find { it.name == '" + name + "' }.id", equalTo((int) tagId));
            assertEquals(note, get(noteId).then().statusCode(200).extract().jsonPath().getMap("$"));
            TestUser.signOut();
        }
    }
}
