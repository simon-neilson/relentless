package app.relentless.training;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link TrainingStats} from logged sets. */
@Service
class TrainingStatsService implements TrainingStats {

    private final WorkoutSessionRepository sessions;
    private final TrainingHistory history;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;

    TrainingStatsService(
            WorkoutSessionRepository sessions,
            TrainingHistory history,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity) {
        this.sessions = sessions;
        this.history = history;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DailyValue> volume(UUID userId, LocalDate from, LocalDate to, String sessionName, UUID exerciseId) {
        rowLevelSecurity.bindUser(userId);
        List<WorkoutSession> done = finished(userId, from, to).stream()
                .filter(s -> sessionName == null
                        || ExerciseService.normal(s.getName()).equals(ExerciseService.normal(sessionName)))
                .toList();
        Map<UUID, Map<UUID, List<SetEntry>>> setsOf = history.setsBySessionAndExercise(done);
        TreeMap<LocalDate, BigDecimal> days = new TreeMap<>();
        for (WorkoutSession s : done) {
            List<TrainingMaths.Figures> figures = setsOf.getOrDefault(s.getId(), Map.of()).entrySet().stream()
                    .filter(e -> exerciseId == null || e.getKey().equals(exerciseId))
                    .flatMap(e -> e.getValue().stream())
                    .map(SetEntry::figures)
                    .toList();
            if (!figures.isEmpty()) {
                days.merge(s.getOccurredOn(), TrainingMaths.volume(figures), BigDecimal::add);
            }
        }
        return series(days);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DailyValue> bestE1rm(UUID userId, UUID exerciseId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        int maxReps = settings.value(userId, "training.e1rmMaxReps").intValue();
        List<WorkoutSession> done = finished(userId, from, to);
        // Only this exercise's sets: every set of every session is many times the rows.
        Map<UUID, List<SetEntry>> setsOf = history.setsOfExercise(done, exerciseId);
        TreeMap<LocalDate, BigDecimal> days = new TreeMap<>();
        for (WorkoutSession s : done) {
            setsOf.getOrDefault(s.getId(), List.of()).stream()
                    .filter(e -> e.getKind().counts() && e.isWeightAndReps())
                    .map(e -> TrainingMaths.e1rm(e.getLoadCounted(), e.getReps(), maxReps))
                    .filter(Objects::nonNull)
                    .max(Comparator.naturalOrder())
                    .ifPresent(best -> days.merge(s.getOccurredOn(), best, BigDecimal::max));
        }
        return series(days);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DailyValue> workouts(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        TreeMap<LocalDate, BigDecimal> days = new TreeMap<>();
        finished(userId, from, to).forEach(s -> days.merge(s.getOccurredOn(), BigDecimal.ONE, BigDecimal::add));
        return series(days);
    }

    private List<WorkoutSession> finished(UUID userId, LocalDate from, LocalDate to) {
        return sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                userId, WorkoutStatus.FINISHED, from, to);
    }

    private static List<DailyValue> series(TreeMap<LocalDate, BigDecimal> days) {
        return days.entrySet().stream()
                .map(e -> new DailyValue(e.getKey(), TrainingMaths.kg(e.getValue())))
                .toList();
    }
}
