// 499: the session is missing or expired during an htmx request (HtmxRequestChecker). Reload the page, so the
// full-page request goes through the Keycloak sign-in and returns here.
document.addEventListener("htmx:responseError", function (event) {
    if (event.detail.xhr.status === 499) {
        window.location.reload();
    }
});
