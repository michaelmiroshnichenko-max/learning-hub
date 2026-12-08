package dev.learninghub.note;

import jakarta.ws.rs.QueryParam;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Filters of the note list page ({@code GET /notes}); also carried on note links so "Back to list" keeps them.
 * Values are lenient: an unknown status is ignored and a bad page number gives page 1, so a hand-edited URL never
 * breaks the page. Links are rebuilt from the parsed values only, never echoed from the request.
 */
public class ListFilter {

    @QueryParam("tag")
    public List<String> tag;

    @QueryParam("status")
    public String status;

    @QueryParam("page")
    public String page;

    public ListFilter() {
    }

    ListFilter(List<String> tag, String status, String page) {
        this.tag = tag;
        this.status = status;
        this.page = page;
    }

    /** Normalised, distinct, non-blank tag names. */
    public List<String> tags() {
        return TagNames.normalise(tag).stream().filter(name -> !name.isEmpty()).toList();
    }

    public LearningStatus status() {
        return LearningStatus.parse(status).orElse(null);
    }

    /** 1-based page number. */
    public int page() {
        try {
            int number = Integer.parseInt(page == null ? "1" : page.strip());
            return Math.clamp(number, 1, NoteListQuery.PAGE_MAX);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    public boolean isEmpty() {
        return tags().isEmpty() && status() == null;
    }

    public boolean has(String tagName) {
        return tags().contains(tagName);
    }

    public boolean statusIs(LearningStatus candidate) {
        return candidate == status();
    }

    /** Query string with the filters and, after page 1, the page; empty when there is nothing to keep. */
    public String query() {
        return queryString(page() > 1 ? page() : null);
    }

    /** List URL for the given 1-based page with the same filters. */
    public String pageUrl(int number) {
        return "/notes" + queryString(number);
    }

    public String listUrl() {
        return "/notes" + query();
    }

    private String queryString(Integer pageNumber) {
        List<String> params = new ArrayList<>();
        tags().forEach(name -> params.add("tag=" + encode(name)));
        if (status() != null) {
            params.add("status=" + status().name());
        }
        if (pageNumber != null) {
            params.add("page=" + pageNumber);
        }
        return params.isEmpty() ? "" : "?" + String.join("&", params);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
