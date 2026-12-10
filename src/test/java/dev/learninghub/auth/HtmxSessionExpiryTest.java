package dev.learninghub.auth;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestBrowser;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import java.net.URL;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * An htmx request (HX-Request: true) without a valid session gets 499 instead of a redirect to Keycloak, which
 * htmx cannot follow across origins; the page script then reloads the page, and the full-page request signs in.
 */
@QuarkusTest
@Tag("FR-1")
class HtmxSessionExpiryTest {

    @TestHTTPResource("/notes")
    URL notes;

    @Test
    void fr1_htmxRequestWithoutSessionGets499WithoutRedirect() {
        given().header("HX-Request", "true").redirects().follow(false)
                .when().get("/notes")
                .then().statusCode(499)
                .header("WWW-Authenticate", equalTo("OIDC"))
                .header("Location", nullValue());
    }

    @Test
    void fr1_htmxRequestWithAStaleSessionCookieGets499() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            TestBrowser.signIn(browser, notes, "alice", "alice");
            String staleCookies = TestBrowser.cookieHeader(browser)
                    .replaceAll("(q_session=)[^;]+", "$1stale");

            given().header("HX-Request", "true").header("Cookie", staleCookies).redirects().follow(false)
                    .when().get("/notes")
                    .then().statusCode(499)
                    .header("Location", nullValue());
        }
    }

    @Test
    void fr1_pageRequestWithoutSessionStillRedirectsToKeycloak() {
        given().redirects().follow(false)
                .when().get("/notes")
                .then().statusCode(302);
    }

    @Test
    void fr1_historyRestoreRequestWithoutSessionGets499() {
        given().header("HX-Request", "true").header("HX-History-Restore-Request", "true").redirects().follow(false)
                .when().get("/notes?page=2")
                .then().statusCode(499)
                .header("Location", nullValue());
    }

    /**
     * HtmlUnit's JavaScript engine cannot compile htmx 2, so the test fires the event htmx fires for a 499 and
     * checks that app.js reloads into the sign-in: htmx:responseError for a request (the htmx-config marks 4xx
     * as errors), htmx:historyCacheMissLoadError for a back/forward history restore.
     */
    @ParameterizedTest
    @ValueSource(strings = {"htmx:responseError", "htmx:historyCacheMissLoadError"})
    void fr1_on499ThePageReloadsAndAsksForLoginAgain(String event) throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            browser.getOptions().setJavaScriptEnabled(true);
            HtmlPage list = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");
            assertTrue(list.asXml().contains("id=\"filters\""), list.asXml());
            // Both the app session and the Keycloak SSO session have expired.
            browser.getCookieManager().clearCookies();

            list.executeJavaScript(htmxError(event, 499));
            browser.waitForBackgroundJavaScript(5_000);

            HtmlPage current = (HtmlPage) browser.getCurrentWindow().getEnclosedPage();
            assertTrue(current.asXml().contains("kc-form-login"), current.getUrl() + "\n" + current.asXml());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"htmx:responseError", "htmx:historyCacheMissLoadError"})
    void fr1_otherErrorsDoNotReloadThePage(String event) throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            browser.getOptions().setJavaScriptEnabled(true);
            HtmlPage list = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");

            list.executeJavaScript(htmxError(event, 500));
            browser.waitForBackgroundJavaScript(1_000);

            assertSame(list, browser.getCurrentWindow().getEnclosedPage());
        }
    }

    private static String htmxError(String event, int status) {
        return "document.getElementById('results').dispatchEvent(new CustomEvent('" + event + "',"
                + " {bubbles: true, detail: {xhr: {status: " + status + "}}}));";
    }
}
