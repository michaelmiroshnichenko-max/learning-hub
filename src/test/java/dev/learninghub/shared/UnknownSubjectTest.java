package dev.learninghub.shared;

import static dev.learninghub.TestUser.DAVE;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.learninghub.TestDb;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** S3b (ADR 0008): a valid realm token whose subject has no account gets 401, and no account is created. */
@QuarkusTest
@Tag("FR-1")
@Tag("FR-9")
class UnknownSubjectTest {

    @Inject
    DataSource dataSource;

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET, /api/notes", "POST, /api/notes", "GET, /api/notes/1", "PUT, /api/notes/1", "GET, /api/tags",
            "DELETE, /api/tags/1"})
    void fr1_fr9_validTokenWithoutAccountReturns401AndCreatesNoAccount(String method, String path) {
        long accountsBefore = TestDb.queryLong(dataSource, "SELECT count(*) FROM account");

        given().auth().oauth2(DAVE.token())
                .contentType(ContentType.JSON).body("{\"title\":\"t\",\"body\":\"b\"}")
                .when().request(method, path)
                .then()
                .statusCode(401)
                .header("WWW-Authenticate", startsWith("Bearer"));

        assertEquals(0, TestDb.queryLong(dataSource, "SELECT count(*) FROM account WHERE subject = ?",
                DAVE.subject()));
        assertEquals(accountsBefore, TestDb.queryLong(dataSource, "SELECT count(*) FROM account"));
    }
}
