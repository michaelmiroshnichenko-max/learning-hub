package dev.learninghub.note;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/** Learning status of a note (FR-11). Transitions are decided by {@link Note#changeStatus} only. */
public enum LearningStatus {
    NEW, LEARNING, LEARNED;

    /** Constants for validation annotations; the static block keeps them in line with the enum values. */
    static final String PATTERN = "NEW|LEARNING|LEARNED";
    static final String ALLOWED_MESSAGE = "must be one of NEW, LEARNING, LEARNED";

    static {
        String names = Arrays.stream(values()).map(Enum::name).collect(Collectors.joining("|"));
        if (!names.equals(PATTERN) || !ALLOWED_MESSAGE.equals("must be one of " + names.replace("|", ", "))) {
            throw new IllegalStateException("LearningStatus constants are out of date: " + names);
        }
    }

    /** Exact, case-sensitive name; empty for anything else, including null. */
    static Optional<LearningStatus> parse(String value) {
        return Arrays.stream(values()).filter(status -> status.name().equals(value)).findFirst();
    }
}