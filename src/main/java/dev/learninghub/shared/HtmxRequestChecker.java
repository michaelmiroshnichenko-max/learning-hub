package dev.learninghub.shared;

import io.quarkus.oidc.JavaScriptRequestChecker;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * htmx requests count as JavaScript requests, so with {@code java-script-auto-redirect=false} a missing or expired
 * session gives 499 instead of a redirect to Keycloak that htmx cannot follow; {@code /static/app.js} then reloads
 * the page, and the full-page request starts the sign-in.
 */
@ApplicationScoped
public class HtmxRequestChecker implements JavaScriptRequestChecker {

    @Override
    public boolean isJavaScriptRequest(RoutingContext context) {
        return "true".equals(context.request().getHeader("HX-Request"));
    }
}
