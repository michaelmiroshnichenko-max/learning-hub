package dev.learninghub.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestBrowser;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import java.net.URL;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlButton;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Sign-out from the pages (FR-1): RP-initiated logout ends the app session and the Keycloak session. */
@QuarkusTest
@Tag("FR-1")
class BrowserSignOutTest {

    @TestHTTPResource("/notes")
    URL notes;

    @Test
    void fr1_logoutEndsBothSessionsAndTheHomePageAsksForLoginAgain() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            HtmlPage signedIn = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");
            HtmlForm logout = signedIn.getFirstByXPath("//form[@action='/logout' and @method='post']");
            HtmlButton button = logout.getFirstByXPath(".//button[@type='submit']");
            assertEquals("Logout", button.asNormalizedText());

            Page afterLogout = button.click();

            String html = afterLogout.getWebResponse().getContentAsString();
            assertTrue(html.contains("kc-form-login"), html);
            assertFalse(browser.getCookieManager().getCookies().stream()
                    .anyMatch(cookie -> cookie.getName().startsWith("q_session")), "session cookie left");

            // The Keycloak SSO session is gone too: the home page shows the login form, not the notes.
            Page home = browser.getPage(new URL(notes, "/"));
            assertTrue(home.getWebResponse().getContentAsString().contains("kc-form-login"));
        }
    }

    @Test
    void fr1_afterLogoutSigningInAgainReturnsToTheNotes() throws Exception {
        try (WebClient browser = TestBrowser.open()) {
            HtmlPage signedIn = (HtmlPage) TestBrowser.signIn(browser, notes, "alice", "alice");
            HtmlForm logout = signedIn.getFirstByXPath("//form[@action='/logout']");
            HtmlPage login = logout.<HtmlButton>getFirstByXPath(".//button").click();

            Page back = TestBrowser.submitLogin(login, "alice", "alice");

            assertEquals(200, back.getWebResponse().getStatusCode());
            assertTrue(back.getUrl().getPath().startsWith("/notes"), back.getUrl().toString());
            assertTrue(back.getWebResponse().getContentAsString().contains("alice (Learner)"));
        }
    }
}
