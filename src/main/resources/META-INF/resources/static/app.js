// 499: the session is missing or expired during an htmx request (HtmxRequestChecker). Reload the page, so the
// full-page request goes through the Keycloak sign-in and returns here. A request fires htmx:responseError; a
// back/forward history restore that misses the htmx cache fires htmx:historyCacheMissLoadError instead.
function reloadOn499(event) {
    if (event.detail.xhr.status === 499) {
        window.location.reload();
    }
}

document.addEventListener("htmx:responseError", reloadOn499);
document.addEventListener("htmx:historyCacheMissLoadError", reloadOn499);
