# UI behaviour

- Search filters the list while typing (300 ms delay) or on Search; changing week, status or a tag chip
  also reloads only the list (HTMX), and the URL keeps `q`, `tag`, `week`, `status`, `page`.
- Clicking a tag chip toggles it in the filter; all selected tags must match; the learning summary counts
  follow the tag filter.
- No notes at all -> "No notes yet" and the New note button; filters match nothing -> "No notes found"
  and "Clear filters".
- Status buttons show only the other two statuses; a click swaps the status block in place (HTMX).
- Delete asks "Delete this note?", then returns to the list; "Back to list" keeps the filters.
- On 422 only the form is re-rendered: values kept, each error under its field, focus on the first error.
- Another user's or an unknown note id shows the same "Note not found" page (404).
- Not logged in -> Keycloak login page; after login back to the same page; Logout ends the session (S5).
