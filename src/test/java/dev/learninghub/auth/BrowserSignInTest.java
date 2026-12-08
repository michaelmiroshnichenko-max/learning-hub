package dev.learninghub.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestBrowser;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.WebResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Browser sign-in with the OIDC code flow on the pages (FR-1, S4H, ADR 0008): client learning-hub-web. */
@QuarkusTest
@Tag("FR-1")
class BrowserSignInTest {

    @TestHTTPResource("/notes")
    URL notes;

    @TestHTTPResource("/notes?status=NEW")
    URL notesWithFilter;

    @Test
    void fr1_pageWithoutSessionRedirectsToKeycloakWithTheWebClient() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            browser.getOptions().setRedirectEnabled(false);

            WebResponse response = browser.getPage(notes).getWebResponse();

            assertEquals(302, response.getStatusCode());
            String location = URLDecoder.decode(response.getResponseHeaderValue("Location"), StandardCharsets.UTF_8);
            assertTrue(location.contains("/realms/learning-hub/protocol/openid-connect/auth"), location);
            assertTrue(location.contains("client_id=learning-hub-web"), location);
            assertTrue(location.contains("redirect_uri=" + notes.getProtocol() + "://" + notes.getAuthority()
                    + "/auth/callback"), location);
        }
    }

    @Test
    void fr1_aliceSignsInAndReturnsToTheOriginalPage() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            Page page = TestBrowser.signIn(browser, notesWithFilter, "alice", "alice");

            WebResponse response = page.getWebResponse();
            assertEquals(200, response.getStatusCode());
            assertEquals(notesWithFilter.toString(), page.getUrl().toString());
            String html = response.getContentAsString();
            assertTrue(html.contains("alice (Learner)"), html);
            assertTrue(html.contains("My learning"), html);
        }
    }

    @Test
    void fr1_wrongPasswordStaysOnTheKeycloakForm() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            Page page = TestBrowser.signIn(browser, notes, "alice", "wrong");

            assertNotEquals(notes.getAuthority(), page.getUrl().getAuthority(), page.getUrl().toString());
            String html = page.getWebResponse().getContentAsString();
            assertTrue(html.contains("Invalid username or password"), html);
            assertTrue(html.contains("kc-form-login"), html);
        }
    }

    @Test
    void fr1_signedInUserWithoutAccountGets401PageWithoutRedirectLoop() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            Page page = TestBrowser.signIn(browser, notes, "dave", "dave");

            WebResponse response = page.getWebResponse();
            assertEquals(401, response.getStatusCode());
            assertEquals(notes.toString(), page.getUrl().toString());
            assertTrue(response.getContentType().startsWith("text/html"), response.getContentType());
            String html = response.getContentAsString();
            assertTrue(html.contains("No account"), html);
            assertFalse(html.contains("kc-form-login"), html);
        }
    }
}
