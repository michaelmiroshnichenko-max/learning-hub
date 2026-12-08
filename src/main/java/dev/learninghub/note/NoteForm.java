package dev.learninghub.note;

import jakarta.validation.ConstraintViolation;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The note form as typed (FR-3, FR-4): values are kept as strings so a 422 page shows exactly what was sent.
 * {@code errors} maps a form field to its messages; the first field with an error gets the focus.
 */
public record NoteForm(Long id, String title, String courseWeek, String tags, String body,
                       Map<String, String> errors) {

    static final String COURSE_WEEK_MESSAGE = "must be a whole number from 1 to 26";
    private static final List<String> FIELDS = List.of("title", "courseWeek", "tags", "body");

    public NoteForm {
        title = title == null ? "" : title;
        courseWeek = courseWeek == null ? "" : courseWeek;
        tags = tags == null ? "" : tags;
        body = body == null ? "" : body;
        errors = errors == null ? Map.of() : Map.copyOf(errors);
    }

    static NoteForm of(Long id, String title, String courseWeek, String tags, String body) {
        return new NoteForm(id, title, courseWeek, tags, body, Map.of());
    }

    static NoteForm of(NoteResponse note) {
        return of(note.id(), note.title(), note.courseWeek() == null ? "" : note.courseWeek().toString(),
                String.join(", ", note.tags()), note.body());
    }

    /** The request the form describes; a course week that is not a whole number is reported by {@link #validate}. */
    NoteRequest toRequest() {
        List<String> tagNames = Arrays.stream(tags.split(",")).filter(name -> !name.isBlank()).toList();
        return new NoteRequest(title, body, parsedCourseWeek(), tagNames);
    }

    /** This form with the violations of {@link #toRequest()} and a course week parse error, if any. */
    NoteForm validate(Set<ConstraintViolation<NoteRequest>> violations) {
        Map<String, String> found = new LinkedHashMap<>();
        if (!courseWeek.isBlank() && parsedCourseWeek() == null) {
            found.put("courseWeek", COURSE_WEEK_MESSAGE);
        }
        violations.stream()
                .sorted((a, b) -> a.getPropertyPath().toString().compareTo(b.getPropertyPath().toString()))
                .forEach(v -> found.merge(v.getPropertyPath().iterator().next().getName(), v.getMessage(),
                        (first, next) -> first.equals(next) ? first : first + "; " + next));
        return new NoteForm(id, title, courseWeek, tags, body, found);
    }

    public boolean isNew() {
        return id == null;
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    public String action() {
        return isNew() ? "/notes" : "/notes/" + id;
    }

    public String cancelUrl() {
        return action();
    }

    public String error(String field) {
        return errors.get(field);
    }

    public boolean focus(String field) {
        return field.equals(FIELDS.stream().filter(errors::containsKey).findFirst().orElse(null));
    }

    private Integer parsedCourseWeek() {
        try {
            return courseWeek.isBlank() ? null : Integer.valueOf(courseWeek.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
