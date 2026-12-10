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

    /**
     * HtmlUnit's JavaScript engine cannot compile htmx 2, so the test fires the event htmx fires for a 499 (the
     * htmx-config marks 4xx as errors: htmx:responseError) and checks that app.js reloads into the sign-in.
     */
    @Test
    void fr1_on499ThePageReloadsAndAsksForLoginAgain() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            browser.getOptions().setJavaScriptEnabled(true);
            HtmlPage list = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");
            assertTrue(list.asXml().contains("id=\"filters\""), list.asXml());
            // Both the app session and the Keycloak SSO session have expired.
            browser.getCookieManager().clearCookies();

            list.executeJavaScript(responseError(499));
            browser.waitForBackgroundJavaScript(5_000);

            HtmlPage current = (HtmlPage) browser.getCurrentWindow().getEnclosedPage();
            assertTrue(current.asXml().contains("kc-form-login"), current.getUrl() + "\n" + current.asXml());
        }
    }

    @Test
    void fr1_otherErrorsDoNotReloadThePage() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            browser.getOptions().setJavaScriptEnabled(true);
            HtmlPage list = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");

            list.executeJavaScript(responseError(500));
            browser.waitForBackgroundJavaScript(1_000);

            assertSame(list, browser.getCurrentWindow().getEnclosedPage());
        }
    }

    private static String responseError(int status) {
        return "document.getElementById('results').dispatchEvent(new CustomEvent('htmx:responseError',"
                + " {bubbles: true, detail: {xhr: {status: " + status + "}}}));";
    }
}
