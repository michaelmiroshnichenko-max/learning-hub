package dev.learninghub.note;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** REST helpers for note tests. Requests run as the user signed in with {@code TestUser#signIn()}. */
final class NoteApi {

    static final String PROBLEM_JSON = "application/problem+json";

    private NoteApi() {
    }

    static Map<String, Object> note(String title, String body, Integer courseWeek) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("title", title);
        json.put("body", body);
        if (courseWeek != null) {
            json.put("courseWeek", courseWeek);
        }
        return json;
    }

    static Map<String, Object> noteWithTags(String title, String... tags) {
        Map<String, Object> json = note(title, "body", null);
        json.put("tags", List.of(tags));
        return json;
    }

    /** Tags are per owner and stay between tests, so each test uses its own names. */
    static String uniqueTag(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    static Map<String, Object> validNote() {
        return note("Panache paging", "Use `Page.of(index, size)`.", 5);
    }

    static Response post(Object body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/api/notes");
    }

    static Response create(Object body) {
        return post(body).then().statusCode(201).extract().response();
    }

    static long createId(Object body) {
        return create(body).jsonPath().getLong("id");
    }

    static Response get(long id) {
        return given().accept(ContentType.JSON).when().get("/api/notes/" + id);
    }

    static Response put(long id, Object body) {
        return given().contentType(ContentType.JSON).body(body).when().put("/api/notes/" + id);
    }

    static Response delete(String path) {
        return given().accept(ContentType.JSON).when().delete(path);
    }

    /**
     * FR-9: a foreign id must be indistinguishable from an unknown one. Both give 404 with the same content type and
     * the same problem body; only the id at the end of {@code instance} (the request path) may differ.
     */
    static void assertSameAsUnknownId(Response foreign, Response unknown) {
        assertEquals(404, foreign.statusCode(), () -> "foreign id: " + foreign.asString());
        assertEquals(404, unknown.statusCode(), () -> "unknown id: " + unknown.asString());
        assertEquals(unknown.contentType(), foreign.contentType());
        assertEquals(problemWithoutId(unknown), problemWithoutId(foreign));
    }

    private static Map<String, Object> problemWithoutId(Response response) {
        Map<String, Object> body = new HashMap<>(response.jsonPath().getMap("$"));
        body.computeIfPresent("instance", (key, value) -> value.toString().replaceAll("/\\d+$", "/{id}"));
        return body;
    }
}
