package app.relentless.stats.source;

import java.util.Map;

/**
 * A day's sessions, by the person's own session types (FR-TRN-39, FR-ACT-06), from a device or
 * logged. None of them changes the day's burn.
 *
 * @param activeMinutes the minutes of sessions that count as exercise, with the minutes of what a hub
 *     sends that isn't a session but still counts, such as its walks
 * @param byType each session type's tally, by the type's key
 */
public record Sessions(double activeMinutes, Map<String, Tally> byType) {

    /** A day with activity but no session. */
    public static final Sessions NONE = new Sessions(0, Map.of());

    public Sessions {
        byType = byType == null ? Map.of() : Map.copyOf(byType);
    }

    /** A type's tally on the day, or an empty one. */
    public Tally of(String typeKey) {
        return byType.getOrDefault(typeKey, Tally.NONE);
    }

    /**
     * One session type's sessions on a day, and what they hold.
     *
     * @param count how many
     * @param minutes their minutes, from those that have them
     * @param km their distance, from those that have one
     * @param longestKm the longest distance, or null when none had one
     * @param shortestKm the shortest distance, or null
     * @param longestMinutes the longest time, or null when none had one
     * @param shortestMinutes the shortest time, or null
     * @param lastKm the last session's distance, or null
     * @param lastMinutes the last session's minutes, or null
     * @param pairedKm the distance of the sessions with both a distance and a time, for a rate
     * @param pairedMinutes the minutes of the same sessions
     */
    public record Tally(
            int count,
            double minutes,
            double km,
            Double longestKm,
            Double shortestKm,
            Double longestMinutes,
            Double shortestMinutes,
            Double lastKm,
            Double lastMinutes,
            double pairedKm,
            double pairedMinutes) {

        public static final Tally NONE = new Tally(0, 0, 0, null, null, null, null, null, null, 0, 0);

        /** This tally with one more session. */
        public Tally plus(Double sessionMinutes, Double sessionKm) {
            boolean paired = sessionKm != null && sessionKm > 0 && sessionMinutes != null && sessionMinutes > 0;
            return new Tally(
                    count + 1,
                    minutes + (sessionMinutes == null ? 0 : sessionMinutes),
                    km + (sessionKm == null ? 0 : sessionKm),
                    max(longestKm, sessionKm),
                    min(shortestKm, sessionKm),
                    max(longestMinutes, sessionMinutes),
                    min(shortestMinutes, sessionMinutes),
                    sessionKm != null ? sessionKm : lastKm,
                    sessionMinutes != null ? sessionMinutes : lastMinutes,
                    pairedKm + (paired ? sessionKm : 0),
                    pairedMinutes + (paired ? sessionMinutes : 0));
        }

        /** Two tallies together, as a category's from its types'. The later one's figures are last. */
        public Tally plus(Tally other) {
            return new Tally(
                    count + other.count,
                    minutes + other.minutes,
                    km + other.km,
                    max(longestKm, other.longestKm),
                    min(shortestKm, other.shortestKm),
                    max(longestMinutes, other.longestMinutes),
                    min(shortestMinutes, other.shortestMinutes),
                    other.lastKm != null ? other.lastKm : lastKm,
                    other.lastMinutes != null ? other.lastMinutes : lastMinutes,
                    pairedKm + other.pairedKm,
                    pairedMinutes + other.pairedMinutes);
        }

        private static Double max(Double a, Double b) {
            if (a == null) {
                return b;
            }
            return b == null ? a : Math.max(a, b);
        }

        private static Double min(Double a, Double b) {
            if (a == null) {
                return b;
            }
            return b == null ? a : Math.min(a, b);
        }
    }
}
