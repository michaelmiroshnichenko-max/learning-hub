package dev.learninghub.shared;

import static dev.learninghub.TestUser.ALICE;
import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** FR-1: every /api endpoint except /api/info needs a valid bearer token. */
@QuarkusTest
@Tag("FR-1")
class ApiAuthenticationTest {

    static Stream<Arguments> protectedEndpoints() {
        return Stream.of(
                Arguments.of("GET", "/api/me"),
                Arguments.of("GET", "/api/notes"),
                Arguments.of("POST", "/api/notes"),
                Arguments.of("GET", "/api/notes/1"),
                Arguments.of("PUT", "/api/notes/1"),
                Arguments.of("GET", "/api/tags"),
                Arguments.of("DELETE", "/api/tags/1"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("protectedEndpoints")
    void fr1_withoutTokenReturns401(String method, String path) {
        assertUnauthorized(method, path, request -> request);
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("protectedEndpoints")
    void fr1_malformedTokenReturns401(String method, String path) {
        assertUnauthorized(method, path, request -> request.auth().oauth2("not-a-jwt"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("protectedEndpoints")
    void fr1_wronglySignedTokenReturns401(String method, String path) {
        String token = withBrokenSignature(ALICE.token());

        assertUnauthorized(method, path, request -> request.auth().oauth2(token));
    }

    @Test
    void fr1_infoIsPublic() {
        given().when().get("/api/info").then().statusCode(200);
    }

    @Test
    void fr1_healthIsPublic() {
        given().when().get("/q/health/ready").then().statusCode(200);
    }

    private static void assertUnauthorized(String method, String path, UnaryOperator<RequestSpecification> auth) {
        auth.apply(given().contentType(ContentType.JSON).body("{\"title\":\"t\",\"body\":\"b\"}"))
                .when().request(method, path)
                .then()
                .statusCode(401);
    }

    /** Keeps header and claims but changes one signature character, so only the signature check can reject it. */
    private static String withBrokenSignature(String token) {
        int signatureStart = token.lastIndexOf('.') + 1;
        int index = signatureStart + 10;
        char replacement = token.charAt(index) == 'A' ? 'B' : 'A';
        return token.substring(0, index) + replacement + token.substring(index + 1);
    }
}
