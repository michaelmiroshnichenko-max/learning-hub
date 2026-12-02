package dev.learninghub.note;

import static dev.learninghub.TestUser.ALICE;
import static dev.learninghub.TestUser.BOB;
import static dev.learninghub.note.NoteApi.create;
import static dev.learninghub.note.NoteApi.noteWithTags;
import static dev.learninghub.note.NoteApi.uniqueTag;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** S2.7: tags are per owner and never leak between users. */
@QuarkusTest
@Tag("FR-9")
class TagPrivacyTest {

    @BeforeEach
    void signIn() {
        ALICE.signIn();
    }

    @AfterEach
    void signOut() {
        TestUser.signOut();
    }

    @Inject
    DataSource dataSource;

    @Test
    void fr9_sameTagNameForTwoOwnersGivesSeparateRows() {
        String name = uniqueTag("shared");
        TestDb.insertTag(dataSource, BOB.id(), name);

        create(noteWithTags("Mine", name));

        assertEquals(1, TestDb.countTags(dataSource, ALICE.id(), name));
        assertEquals(1, TestDb.countTags(dataSource, BOB.id(), name));
    }

    @Test
    void fr9_tagListNeverShowsOtherOwnersTags() {
        String name = uniqueTag("b-secret");
        TestDb.insertTag(dataSource, BOB.id(), name);

        given().when().get("/api/tags").then().statusCode(200).body("name", not(hasItem(name)));
    }
}
