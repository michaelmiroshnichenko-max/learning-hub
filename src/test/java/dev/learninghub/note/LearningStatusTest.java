package dev.learninghub.note;

import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.note.NoteApi.PROBLEM_JSON;
import static dev.learninghub.note.NoteApi.createId;
import static dev.learninghub.note.NoteApi.get;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.patchStatus;
import static dev.learninghub.note.NoteApi.progress;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static dev.learninghub.note.NoteApi.validNote;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FR-11 learning status of bob's own notes: transitions, invalid values, list filter and summary. */
@QuarkusTest
@Tag("FR-11")
class LearningStatusTest {

    private static final List<String> STATUSES = List.of("NEW", "LEARNING", "LEARNED");

    @Inject
    DataSource dataSource;

    @BeforeEach
    void signIn() {
        BOB.signIn();
    }

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Test
    void fr11_newNoteStartsAsNew() {
        long id = createId(validNote());

        get(id).then().statusCode(200).body("status", equalTo("NEW"));
        assertEquals(Optional.of("NEW"), status(id));
    }

    /** All 9 pairs: FR-11 allows any change, including back to an earlier status and to the same status. */
    static Stream<Arguments> everyTransition() {
        return STATUSES.stream().flatMap(from -> STATUSES.stream().map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("everyTransition")
    void fr11_everyTransitionIsAllowed(String from, String to) {
        long id = createId(validNote());
        if (!from.equals("NEW")) {
            patchStatus(id, from).then().statusCode(200);
        }
        String updatedAt = get(id).jsonPath().getString("updatedAt");

        patchStatus(id, to).then()
                .statusCode(200)
                .body("id", equalTo((int) id))
                .body("status", equalTo(to));

        assertEquals(Optional.of(to), status(id));
        get(id).then().body("status", equalTo(to)).body("updatedAt", equalTo(updatedAt));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"DONE", "", "learned ", "IN_PROGRESS"})
    void fr11_invalidStatusIsRejectedAndChangesNothing(String invalid) {
        long id = createId(validNote());
        patchStatus(id, "LEARNING").then().statusCode(200);

        patchStatus(id, invalid).then()
                .statusCode(422)
                .contentType(PROBLEM_JSON)
                .body("errors.field", contains("status"))
                .body("errors[0].message", equalTo("must be one of NEW, LEARNING, LEARNED"));

        assertEquals(Optional.of("LEARNING"), status(id));
    }

    @Test
    void fr11_wrongJsonTypeForStatusIsRejected() {
        long id = createId(validNote());

        given().contentType("application/json").body("{\"status\": 1}")
                .when().patch("/api/notes/" + id + "/status")
                .then().statusCode(422).body("errors.field", contains("status"));

        assertEquals(Optional.of("NEW"), status(id));
    }

    @Test
    void fr11_listFiltersByStatusCombinedWithTags() {
        String tag = uniqueTag("status");
        long fresh = createId(noteWithTags("fresh", tag));
        long learning = createId(noteWithTags("learning", tag));
        long learned = createId(noteWithTags("learned", tag));
        patchStatus(learning, "LEARNING").then().statusCode(200);
        patchStatus(learned, "LEARNED").then().statusCode(200);

        given().queryParam("tag", tag).queryParam("status", "LEARNING").when().get("/api/notes").then()
                .statusCode(200)
                .body("items.id", contains((int) learning))
                .body("items[0].status", equalTo("LEARNING"))
                .body("totalItems", equalTo(1));
        given().queryParam("tag", tag).when().get("/api/notes").then()
                .statusCode(200)
                .body("items.id", containsInAnyOrder((int) fresh, (int) learning, (int) learned))
                .body("items.status", containsInAnyOrder("NEW", "LEARNING", "LEARNED"));
    }

    @Test
    void fr11_listRejectsUnknownStatusFilter() {
        given().queryParam("status", "DONE").when().get("/api/notes").then()
                .statusCode(422)
                .contentType(PROBLEM_JSON)
                .body("errors.field", contains("status"))
                .body("errors[0].message", equalTo("must be one of NEW, LEARNING, LEARNED"));
    }

    @Test
    void fr11_summaryForATagCountsPerStatusWithLearnedPercentRoundedDown() {
        String tag = uniqueTag("summary");
        createId(noteWithTags("a", tag));
        patchStatus(createId(noteWithTags("b", tag)), "LEARNING").then().statusCode(200);
        patchStatus(createId(noteWithTags("c", tag)), "LEARNED").then().statusCode(200);
        createId(noteWithTags("untagged-is-not-counted", uniqueTag("other")));

        progress(tag.toUpperCase()).then()
                .statusCode(200)
                .body("tag", equalTo(tag))
                .body("counts.NEW", equalTo(1))
                .body("counts.LEARNING", equalTo(1))
                .body("counts.LEARNED", equalTo(1))
                .body("total", equalTo(3))
                .body("learnedPercent", equalTo(33));
    }

    @Test
    void fr11_summaryWithoutTagCountsAllOwnNotes() {
        createId(validNote());
        long[] expected = STATUSES.stream().mapToLong(s -> TestDb.queryLong(dataSource,
                "SELECT count(*) FROM note WHERE owner_id = ?::uuid AND status = ?", BOB.id(), s)).toArray();
        long total = expected[0] + expected[1] + expected[2];

        progress(null).then()
                .statusCode(200)
                .body("tag", equalTo(null))
                .body("counts.NEW", equalTo((int) expected[0]))
                .body("counts.LEARNING", equalTo((int) expected[1]))
                .body("counts.LEARNED", equalTo((int) expected[2]))
                .body("total", equalTo((int) total))
                .body("learnedPercent", equalTo((int) (expected[2] * 100 / total)));
    }

    @Test
    void fr11_summaryOfUnknownTagIsAllZeros() {
        progress(uniqueTag("unknown")).then()
                .statusCode(200)
                .body("counts.NEW", equalTo(0))
                .body("counts.LEARNING", equalTo(0))
                .body("counts.LEARNED", equalTo(0))
                .body("total", equalTo(0))
                .body("learnedPercent", equalTo(0));
    }

    private Optional<String> status(long noteId) {
        return TestDb.queryString(dataSource, "SELECT status FROM note WHERE id = ?", noteId);
    }
}
