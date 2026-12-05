package dev.learninghub.note;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Body of {@code PATCH /api/notes/{id}/status} (FR-11). A string, not the enum, so a wrong value gives 422 with
 * {@code field} = {@code status} and the allowed values instead of a generic type error.
 */
public record StatusRequest(
        @NotNull(message = LearningStatus.ALLOWED_MESSAGE)
        @Pattern(regexp = LearningStatus.PATTERN, message = LearningStatus.ALLOWED_MESSAGE)
        @Schema(enumeration = {"NEW", "LEARNING", "LEARNED"}, required = true)
        String status) {

    LearningStatus learningStatus() {
        return LearningStatus.parse(status).orElseThrow();
    }
}
