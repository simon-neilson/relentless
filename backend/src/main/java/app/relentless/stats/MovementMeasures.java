package app.relentless.stats;

import java.util.List;

/**
 * Active hours and the longest spell without movement (FR-ACT-06), from a day's steps hour by hour.
 * Pure arithmetic: which hours have passed and which are waking hours come from the caller.
 */
final class MovementMeasures {

    private MovementMeasures() {}

    /**
     * The hours before {@code end} with at least {@code threshold} steps.
     *
     * @param end the hour after the last to look at: 24 for a whole day
     */
    static int activeHours(List<Double> steps, int threshold, int end) {
        int active = 0;
        for (int hour = 0; hour < Math.min(end, steps.size()); hour++) {
            if (steps.get(hour) >= threshold) {
                active++;
            }
        }
        return active;
    }

    /**
     * The longest run of hours from {@code from} up to (not including) {@code to} with fewer than
     * {@code threshold} steps, or null when there's no such hour to look at.
     */
    static Integer longestStill(List<Double> steps, int threshold, int from, int to) {
        int start = Math.max(0, from);
        int end = Math.min(to, steps.size());
        if (end <= start) {
            return null;
        }
        int longest = 0;
        int run = 0;
        for (int hour = start; hour < end; hour++) {
            if (steps.get(hour) < threshold) {
                run++;
                longest = Math.max(longest, run);
            } else {
                run = 0;
            }
        }
        return longest;
    }
}
