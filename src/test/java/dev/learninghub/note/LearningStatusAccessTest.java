package dev.learninghub.note;

import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.TestUser.CAROL;
import static dev.learninghub.TestUser.ERIN;
import static dev.learninghub.note.NoteApi.PROBLEM_JSON;
import static dev.learninghub.note.NoteApi.assertSameAsUnknownId;
import static dev.learninghub.note.NoteApi.createId;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.patchStatus;
import static dev.learninghub.note.NoteApi.progress;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static dev.learninghub.note.NoteApi.validNote;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** FR-9 for learning status (FR-11): bob owns the notes, carol is another user, erin has admin only. */
@QuarkusTest
@Tag("FR-9")
@Tag("FR-11")
class LearningStatusAccessTest {

    private static final long UNKNOWN_ID = Long.MAX_VALUE;

    @Inject
    DataSource dataSource;

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Test
    void carolCannotChangeStatusOfBobsNote() {
        BOB.signIn();
        long bobs = createId(validNote());
        patchStatus(bobs, "LEARNING").then().statusCode(200);

        CAROL.signIn();
        Response foreign = patchStatus(bobs, "LEARNED");

        assertSameAsUnknownId(foreign, patchStatus(UNKNOWN_ID, "LEARNED"));
        assertEquals(Optional.of("LEARNING"), status(bobs));
    }

    @Test
    void carolsSummaryNeverCountsBobsNotes() {
        CAROL.signIn();
        Map<String, Object> before = progress(null).then().statusCode(200).extract().jsonPath().getMap("$");

        BOB.signIn();
        patchStatus(createId(validNote()), "LEARNED").then().statusCode(200);
        patchStatus(createId(validNote()), "LEARNING").then().statusCode(200);
        createId(validNote());

        CAROL.signIn();
        Response after = progress(null);
        after.then().statusCode(200)
                .body("counts.NEW", equalTo((int) count(CAROL.id(), "NEW")))
                .body("counts.LEARNING", equalTo((int) count(CAROL.id(), "LEARNING")))
                .body("counts.LEARNED", equalTo((int) count(CAROL.id(), "LEARNED")))
                .body("total", equalTo((int) TestDb.queryLong(dataSource,
                        "SELECT count(*) FROM note WHERE owner_id = ?::uuid", CAROL.id())));
        assertEquals(before, after.jsonPath().getMap("$"));
    }

    @Test
    void carolsSummaryForBobsTagIsAllZeros() {
        BOB.signIn();
        String bobsTag = uniqueTag("bob");
        createId(noteWithTags("bob-1", bobsTag));
        patchStatus(createId(noteWithTags("bob-2", bobsTag)), "LEARNED").then().statusCode(200);
        progress(bobsTag).then().statusCode(200).body("total", equalTo(2));

        CAROL.signIn();
        progress(bobsTag).then()
                .statusCode(200)
                .body("counts.NEW", equalTo(0))
                .body("counts.LEARNING", equalTo(0))
                .body("counts.LEARNED", equalTo(0))
                .body("total", equalTo(0))
                .body("learnedPercent", equalTo(0));
    }

    @Test
    @Tag("FR-2")
    void adminOnlyCannotUseLearningStatus() {
        BOB.signIn();
        long bobs = createId(validNote());

        ERIN.signIn();
        patchStatus(bobs, "LEARNED").then().statusCode(403).contentType(PROBLEM_JSON);
        progress(null).then().statusCode(403).contentType(PROBLEM_JSON);

        assertEquals(Optional.of("NEW"), status(bobs));
    }

    private long count(String ownerId, String status) {
        return TestDb.queryLong(dataSource, "SELECT count(*) FROM note WHERE owner_id = ?::uuid AND status = ?",
                ownerId, status);
    }

    private Optional<String> status(long noteId) {
        return TestDb.queryString(dataSource, "SELECT status FROM note WHERE id = ?", noteId);
    }
}
