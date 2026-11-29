package app.relentless.imports;

import app.relentless.imports.ImportsApi.GridSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the sessions and exercise names from a gym-block grid, so they can start Train's exercise library
 * (FR-TRN-02, FR-BACK-06). The grid runs weeks across and sessions and exercises down (FR-TRN-16):
 *
 * <ul>
 *   <li>The header row is the first with two or more week cells, such as "Week 1". The label columns are the
 *       ones before the first week.
 *   <li>With two label columns, the first is the session (carried down while blank) and the second the
 *       exercise.
 *   <li>With one, a label row with sets in it, such as "80x8", is an exercise; one without is the next
 *       session's heading. Another header row further down can name a session too.
 *   <li>Rows labelled total, volume and the like are skipped. Exercises before any session heading go under
 *       the sheet's name.
 * </ul>
 *
 * Only names are read here. The sets themselves stay in the spreadsheet until Train can import past sessions.
 */
final class GymGrid {

    /** Train's limits for one import: sessions, exercises in a session, and name lengths. */
    static final int MAX_SESSIONS = 14;

    static final int MAX_EXERCISES = 30;
    static final int MAX_SESSION_NAME = 40;
    static final int MAX_EXERCISE_NAME = 80;

    /** Totals and volumes ("Total", "Push volume"), and bare heading words ("Exercise", "Session"). */
    private static final Pattern SKIP = Pattern.compile("(?i)^(total|totals|volume|vol|sum)\\b.*"
            + "|.*\\b(total|totals|volume)$"
            + "|^(week|wk|date|exercise|exercises|session|sessions|notes?)$");

    /** A bodyweight set, such as "BWx6" or "BW + 10 kg x 5". Loaded sets use {@link Headers#SETS}. */
    private static final Pattern BODYWEIGHT =
            Pattern.compile("(?i)^bw\\s*[+-]?\\s*\\d*(\\.\\d+)?\\s*(kg|lb|lbs)?\\s*[x×]\\s*\\d+");

    private static final Pattern NUMBER = Pattern.compile("^[\\d.,%\\s+-]+$");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private GymGrid() {}

    /** The grid's sessions, in order, each with its exercises in order; empty when no names are found. */
    static List<GridSession> sessions(String sheetName, List<List<String>> grid) {
        int header = -1;
        int firstWeek = 0;
        for (int r = 0; r < Math.min(20, grid.size()); r++) {
            List<String> row = grid.get(r);
            if (weeks(row) >= 2) {
                header = r;
                firstWeek = firstWeek(row);
                break;
            }
        }
        int labels = Math.max(1, firstWeek);
        Map<String, Set<String>> sessions = new LinkedHashMap<>();
        String fallback = name(sheetName, MAX_SESSION_NAME);
        // A label beside the first weeks, as in a block per session, names the first session.
        String current = header < 0 ? null : label(grid.get(header), 0);
        if (current != null) {
            current = name(current, MAX_SESSION_NAME);
        }
        for (int r = header + 1; r < grid.size(); r++) {
            List<String> row = grid.get(r);
            if (weeks(row) >= 2) {
                String heading = label(row, 0);
                if (heading != null) {
                    current = name(heading, MAX_SESSION_NAME);
                }
                continue;
            }
            if (labels >= 2) {
                String session = label(row, 0);
                if (session != null) {
                    current = name(session, MAX_SESSION_NAME);
                }
                String exercise = label(row, labels - 1);
                if (exercise != null) {
                    add(sessions, current == null ? fallback : current, exercise);
                }
                continue;
            }
            String label = label(row, 0);
            if (label == null) {
                continue;
            }
            if (hasSets(row, labels)) {
                add(sessions, current == null ? fallback : current, label);
            } else {
                current = name(label, MAX_SESSION_NAME);
            }
        }
        List<GridSession> result = new ArrayList<>();
        for (Map.Entry<String, Set<String>> session : sessions.entrySet()) {
            if (result.size() == MAX_SESSIONS) {
                break;
            }
            result.add(new GridSession(
                    session.getKey(),
                    session.getValue().stream().limit(MAX_EXERCISES).toList()));
        }
        return result;
    }

    /** How many distinct exercise names the sessions hold. */
    static int exercises(List<GridSession> sessions) {
        Set<String> names = new LinkedHashSet<>();
        sessions.forEach(s -> s.exercises().forEach(e -> names.add(e.toLowerCase(Locale.ROOT))));
        return names.size();
    }

    private static void add(Map<String, Set<String>> sessions, String session, String exercise) {
        Set<String> names = sessions.computeIfAbsent(session, k -> new LinkedHashSet<>());
        String name = name(exercise, MAX_EXERCISE_NAME);
        if (names.stream().noneMatch(n -> n.equalsIgnoreCase(name))) {
            names.add(name);
        }
    }

    private static int weeks(List<String> row) {
        return (int) row.stream()
                .filter(c -> Headers.WEEK.matcher(c.strip()).matches())
                .count();
    }

    private static int firstWeek(List<String> row) {
        for (int c = 0; c < row.size(); c++) {
            if (Headers.WEEK.matcher(row.get(c).strip()).matches()) {
                return c;
            }
        }
        return 0;
    }

    private static boolean hasSets(List<String> row, int from) {
        for (int c = from; c < row.size(); c++) {
            if (isSet(row.get(c).strip())) {
                return true;
            }
        }
        return false;
    }

    /** A cell that names a session or an exercise: not blank, not a number, not a total or a heading word. */
    private static String label(List<String> row, int column) {
        if (column >= row.size()) {
            return null;
        }
        String cell = SPACES.matcher(row.get(column).strip()).replaceAll(" ");
        if (cell.isEmpty()
                || NUMBER.matcher(cell).matches()
                || SKIP.matcher(cell).matches()
                || isSet(cell)) {
            return null;
        }
        return cell;
    }

    private static boolean isSet(String cell) {
        return Headers.SETS.matcher(cell).find() || BODYWEIGHT.matcher(cell).find();
    }

    private static String name(String text, int max) {
        String name = SPACES.matcher(text.strip()).replaceAll(" ");
        return name.length() > max ? name.substring(0, max).strip() : name;
    }
}
