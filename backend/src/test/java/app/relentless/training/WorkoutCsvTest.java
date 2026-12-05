package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.training.WorkoutCsv.Layout;
import app.relentless.training.WorkoutCsv.Lift;
import app.relentless.training.WorkoutCsv.Unit;
import app.relentless.training.WorkoutCsv.Workout;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;

/** Reading workout app exports (FR-TRN-50), in both layouts. Every figure is made up. */
class WorkoutCsvTest {

    private static final String SET_ORDER = """
            Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE
            2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),W,40,10,0,0,,"Felt good, ""easy"" today",
            2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),1,60,8,0,0,,"Felt good, ""easy"" today",8
            2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),F,60,6,0,0,last one,"Felt good, ""easy"" today",
            2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),Rest Timer,0,0,0,90,,,
            2026-05-04 07:30:00,Morning A,1h 5m,Plank,1,0,0,0,45,,,
            2026-05-06 18:00:00,Evening B,45m,Squat (Barbell),D,50,12,0,0,,,
            """;

    private static final String SNAKE = """
            "title","start_time","end_time","description","exercise_title","superset_id","exercise_notes","set_index","set_type","weight_lbs","reps","distance_miles","duration_seconds","rpe"
            "Pull day","12 May 2026, 06:15","12 May 2026, 07:05","","Lat Pulldown (Cable)",,"",0,"warmup",50,12,,,
            "Pull day","12 May 2026, 06:15","12 May 2026, 07:05","","Lat Pulldown (Cable)",,"",1,"normal",100,10,,,8.5
            "Pull day","12 May 2026, 06:15","12 May 2026, 07:05","","Lat Pulldown (Cable)",,"",2,"failure",100,7,,,
            "Pull day","12 May 2026, 06:15","12 May 2026, 07:05","","Rowing",,"",0,"normal",,,1,600,
            """;

    @Test
    void readsTheSetOrderLayoutWithItsKindsTimesAndRestTimersLeftOut() {
        WorkoutCsv.File file = read(SET_ORDER, null);

        assertThat(file.layout()).isEqualTo(Layout.SET_ORDER);
        assertThat(file.unit()).isEqualTo(Unit.KG);
        assertThat(file.unitFromFile()).isFalse();
        assertThat(file.skippedRows()).isEqualTo(1);
        assertThat(file.workouts()).hasSize(2);

        Workout first = file.workouts().getFirst();
        assertThat(first.title()).isEqualTo("Morning A");
        assertThat(first.start()).isEqualTo(LocalDateTime.of(2026, 5, 4, 7, 30));
        assertThat(first.end()).isEqualTo(LocalDateTime.of(2026, 5, 4, 8, 35));
        assertThat(first.notes()).isEqualTo("Felt good, \"easy\" today");
        assertThat(first.exercises()).hasSize(2);

        var bench = first.exercises().getFirst();
        assertThat(bench.name()).isEqualTo("Bench Press (Barbell)");
        assertThat(bench.sets())
                .extracting(Lift::kind)
                .containsExactly(SetKind.WARMUP, SetKind.WORKING, SetKind.WORKING);
        assertThat(bench.sets().get(1).rpe()).isEqualByComparingTo("8");
        assertThat(bench.sets().get(2).failure()).isTrue();
        assertThat(bench.sets().get(2).notes()).isEqualTo("last one");

        Lift plank = first.exercises().get(1).sets().getFirst();
        assertThat(plank.weightKg()).isNull();
        assertThat(plank.reps()).isNull();
        assertThat(plank.seconds()).isEqualTo(45);

        assertThat(file.workouts()
                        .get(1)
                        .exercises()
                        .getFirst()
                        .sets()
                        .getFirst()
                        .kind())
                .isEqualTo(SetKind.DROP);
    }

    @Test
    void aSetOrderFileWithoutAUnitIsReadInTheOneGiven() {
        WorkoutCsv.File file = read(SET_ORDER, Unit.LB);

        assertThat(file.unit()).isEqualTo(Unit.LB);
        assertThat(file.unitFromFile()).isFalse();
        Lift working = file.workouts().getFirst().exercises().getFirst().sets().get(1);
        assertThat(working.amount()).isEqualByComparingTo("60");
        assertThat(working.weightKg()).isEqualByComparingTo(new BigDecimal("60").multiply(WorkoutCsv.KG_PER_LB));
    }

    @Test
    void aUnitInTheHeadingIsTheFilesOwn() {
        String csv = SET_ORDER.replace("Weight,Reps", "Weight (lbs),Reps");

        WorkoutCsv.File file = read(csv, Unit.KG);

        assertThat(file.unit()).isEqualTo(Unit.LB);
        assertThat(file.unitFromFile()).isTrue();
    }

    @Test
    void readsTheSnakeCaseLayoutInPoundsAndMiles() {
        WorkoutCsv.File file = read(SNAKE, Unit.KG);

        assertThat(file.layout()).isEqualTo(Layout.SNAKE_CASE);
        assertThat(file.unit()).isEqualTo(Unit.LB);
        assertThat(file.unitFromFile()).isTrue();
        Workout w = file.workouts().getFirst();
        assertThat(w.start()).isEqualTo(LocalDateTime.of(2026, 5, 12, 6, 15));
        assertThat(w.end()).isEqualTo(LocalDateTime.of(2026, 5, 12, 7, 5));

        var pulldown = w.exercises().getFirst().sets();
        assertThat(pulldown).extracting(Lift::kind).containsExactly(SetKind.WARMUP, SetKind.WORKING, SetKind.WORKING);
        assertThat(pulldown.get(1).weightKg()).isEqualByComparingTo("45.359237");
        assertThat(pulldown.get(1).rpe()).isEqualByComparingTo("8.5");
        assertThat(pulldown.get(2).failure()).isTrue();

        Lift row = w.exercises().get(1).sets().getFirst();
        assertThat(row.meters()).isEqualByComparingTo("1609.3");
        assertThat(row.seconds()).isEqualTo(600);
    }

    @Test
    void readsSemicolonFilesWithDecimalCommas() {
        String csv = """
                Date;Workout Name;Exercise Name;Set Order;Weight (kg);Reps
                2026-05-04 07:30;Morning A;Curl;1;12,5;10
                """;

        Lift curl = read(csv, null)
                .workouts()
                .getFirst()
                .exercises()
                .getFirst()
                .sets()
                .getFirst();

        assertThat(curl.weightKg()).isEqualByComparingTo("12.5");
        assertThat(curl.reps()).isEqualTo(10);
    }

    @Test
    void readsTheWaysDatesAreWritten() {
        assertThat(WorkoutCsv.dateTime("2026-05-04 07:30:00")).isEqualTo(LocalDateTime.of(2026, 5, 4, 7, 30));
        assertThat(WorkoutCsv.dateTime("4 May 2026, 07:30")).isEqualTo(LocalDateTime.of(2026, 5, 4, 7, 30));
        assertThat(WorkoutCsv.dateTime("Sept. 4, 2026, 7:30 p.m.")).isEqualTo(LocalDateTime.of(2026, 9, 4, 19, 30));
        assertThat(WorkoutCsv.spacedDuration("1h 5m")).isEqualTo(3900);
        assertThat(WorkoutCsv.spacedDuration("45m")).isEqualTo(2700);
        assertThat(WorkoutCsv.spacedDuration("")).isNull();
        // No session runs past a day, and figures that big are never read as one.
        assertThat(WorkoutCsv.spacedDuration("99999999999h")).isNull();
        assertThat(WorkoutCsv.spacedDuration("99999999999")).isNull();
        assertThat(WorkoutCsv.spacedDuration("25h")).isNull();
    }

    @Test
    void aFileOfAnotherShapeIsRefused() {
        assertThatThrownBy(() -> read("Name,Amount\nCoffee,4.50\n", null))
                .isInstanceOfSatisfying(
                        ErrorResponseException.class,
                        e -> assertThat(e.getBody().getDetail()).contains("doesn't look like a workout export"));
    }

    private static WorkoutCsv.File read(String csv, Unit unit) {
        return WorkoutCsv.read(csv.getBytes(StandardCharsets.UTF_8), unit);
    }
}
