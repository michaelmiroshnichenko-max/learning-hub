package dev.learninghub;

import java.io.IOException;
import java.net.URL;
import java.util.stream.Collectors;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlPage;

/**
 * A browser for the OIDC code flow (S4H) against the Keycloak Dev Services realm. JavaScript is off: the Keycloak
 * login form and the pages work without it. Failing status codes are returned, not thrown, so tests can check them.
 */
public final class TestBrowser {

    private TestBrowser() {
    }

    public static WebClient open() {
        WebClient client = new WebClient();
        client.getOptions().setJavaScriptEnabled(false);
        client.getOptions().setCssEnabled(false);
        client.getOptions().setThrowExceptionOnFailingStatusCode(false);
        client.getOptions().setThrowExceptionOnScriptError(false);
        return client;
    }

    /** Opens {@code url}, which must lead to the Keycloak login form, and submits it. */
    public static Page signIn(WebClient client, URL url, String username, String password) throws IOException {
        return submitLogin(client.getPage(url), username, password);
    }

    /** Fills in and submits the Keycloak login form shown on {@code login}. */
    public static Page submitLogin(HtmlPage login, String username, String password) throws IOException {
        HtmlForm form = login.getHtmlElementById("kc-form-login");
        form.getInputByName("username").setValue(username);
        form.getInputByName("password").setValue(password);
        return login.getHtmlElementById("kc-login").click();
    }

    /** The browser's cookies as a {@code Cookie} header value. */
    public static String cookieHeader(WebClient client) {
        return client.getCookieManager().getCookies().stream()
                .map(cookie -> cookie.getName() + "=" + cookie.getValue())
                .collect(Collectors.joining("; "));
    }
}
