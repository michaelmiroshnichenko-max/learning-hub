package dev.learninghub.note;

import java.util.Map;

/**
 * Learning summary of the current Learner's own notes (FR-11). {@code counts} has every status, zero included;
 * {@code tag} is the normalised tag the summary is limited to, or null. {@code learnedPercent} is rounded down
 * and 0 when {@code total} is 0.
 */
public record LearningProgress(String tag, Map<LearningStatus, Long> counts, long total, int learnedPercent) {

    static LearningProgress of(String tag, Map<LearningStatus, Long> counts) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        int percent = total == 0 ? 0 : (int) (counts.get(LearningStatus.LEARNED) * 100 / total);
        return new LearningProgress(tag, counts, total, percent);
    }
}
