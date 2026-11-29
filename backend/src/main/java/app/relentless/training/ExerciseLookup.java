package app.relentless.training;

import app.relentless.common.db.RowLevelSecurity;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Finds an exercise by what the user calls it, for the tools. */
@Component
class ExerciseLookup {

    private final ExerciseRepository exercises;
    private final UserCalendar calendar;
    private final RowLevelSecurity rowLevelSecurity;

    ExerciseLookup(ExerciseRepository exercises, UserCalendar calendar, RowLevelSecurity rowLevelSecurity) {
        this.exercises = exercises;
        this.calendar = calendar;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** By id, exact name or alias, or else the one name containing the words. */
    @Transactional(readOnly = true)
    public UUID resolve(UUID userId, String said) {
        rowLevelSecurity.bindUser(userId);
        String wanted = ExerciseService.normal(said);
        if (wanted.isEmpty()) {
            throw new IllegalArgumentException("Name the exercise.");
        }
        List<Exercise> all = exercises.findByUserIdOrderByNameAsc(userId);
        for (Exercise e : all) {
            if (String.valueOf(e.getId()).equals(wanted)
                    || ExerciseService.normal(e.getName()).equals(wanted)
                    || e.getAliases().stream()
                            .anyMatch(a -> ExerciseService.normal(a).equals(wanted))) {
                return e.getId();
            }
        }
        List<Exercise> partial = all.stream()
                .filter(e ->
                        !e.isArchived() && ExerciseService.normal(e.getName()).contains(wanted))
                .toList();
        if (partial.size() == 1) {
            return partial.getFirst().getId();
        }
        throw new IllegalArgumentException(
                partial.isEmpty()
                        ? "No exercise is called that."
                        : "Several exercises match: "
                                + String.join(
                                        ", ",
                                        partial.stream().map(Exercise::getName).toList()) + ".");
    }

    @Transactional(readOnly = true)
    public LocalDate today(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return calendar.today(userId);
    }
}
