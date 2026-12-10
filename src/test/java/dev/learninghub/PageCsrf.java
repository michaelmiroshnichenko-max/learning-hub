package dev.learninghub;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The CSRF token of a page (quarkus-rest-csrf): the {@code csrf-token} cookie plus the token the layout puts into
 * {@code hx-headers}. Page tests add both to state-changing requests, as the browser does.
 */
public record PageCsrf(String cookie, String token) {

    public static final String COOKIE = "csrf-token";
    public static final String HEADER = "X-CSRF-TOKEN";
    public static final String FIELD = "csrf-token";

    private static final Pattern HX_HEADERS =
            Pattern.compile("<body hx-headers='\\{\"" + HEADER + "\":\"([A-Za-z0-9_-]+)\"\\}'>");

    /** Loads {@code path} as the current {@code TestUser} and reads the token from the page. */
    public static PageCsrf of(String path) {
        Response page = given().accept(ContentType.HTML).when().get(path);
        page.then().statusCode(200);
        Matcher matcher = HX_HEADERS.matcher(page.asString());
        if (!matcher.find()) {
            throw new AssertionError("No CSRF token in hx-headers of " + path + ":\n" + page.asString());
        }
        return new PageCsrf(page.cookie(COOKIE), matcher.group(1));
    }

    /** A request as htmx sends it: the cookie and the token header. */
    public RequestSpecification header(RequestSpecification spec) {
        return spec.cookie(COOKIE, cookie).header(HEADER, token);
    }
}
