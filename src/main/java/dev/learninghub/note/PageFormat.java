package dev.learninghub.note;

import io.quarkus.qute.TemplateExtension;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

/** Template extensions of the note pages. Times are shown in UTC; the API also returns UTC. */
@TemplateExtension
final class PageFormat {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneOffset.UTC);

    private PageFormat() {
    }

    static String formatted(Instant instant) {
        return instant == null ? "" : DATE_TIME.format(instant);
    }

    /** The statuses a note can change to from this one (FR-11). */
    static List<LearningStatus> others(LearningStatus status) {
        return Arrays.stream(LearningStatus.values()).filter(candidate -> candidate != status).toList();
    }
}
