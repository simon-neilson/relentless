package app.relentless.training;

import app.relentless.sessions.SessionCatalog.SetRecord;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/** What a set records (FR-TRN-40): the quantities, kept as lower-case names. */
final class SetRecords {

    /** What an exercise records when nothing else says: weight and reps, as every exercise so far. */
    static final List<SetRecord> WEIGHT_AND_REPS = List.of(SetRecord.WEIGHT, SetRecord.REPS);

    private SetRecords() {}

    /** The quantities in their fixed order, unknown names left out; weight and reps if none are left. */
    static List<SetRecord> parse(Collection<String> names) {
        EnumSet<SetRecord> found = EnumSet.noneOf(SetRecord.class);
        if (names != null) {
            for (String name : names) {
                SetRecord.parse(name).ifPresent(found::add);
            }
        }
        return found.isEmpty() ? WEIGHT_AND_REPS : List.copyOf(found);
    }

    /** The names to store, in the fixed order. */
    static List<String> names(Collection<SetRecord> records) {
        EnumSet<SetRecord> set =
                records == null || records.isEmpty() ? EnumSet.copyOf(WEIGHT_AND_REPS) : EnumSet.copyOf(records);
        return set.stream().map(r -> r.name().toLowerCase(Locale.ROOT)).toList();
    }

    /** Whether these are weight and reps, the quantities strength training is judged by. */
    static boolean weightAndReps(Collection<SetRecord> records) {
        return records.contains(SetRecord.WEIGHT) && records.contains(SetRecord.REPS);
    }
}
