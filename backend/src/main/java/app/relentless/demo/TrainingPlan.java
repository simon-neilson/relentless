package app.relentless.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * When a persona trained and what they lifted (SPEC FR-ACC-12), worked out from the persona and the
 * day its profile was built, so the history, the live feed and the watch's record of each session
 * agree without being stored.
 *
 * <p>Blocks run one after another from the start of the history: a session on each of a block's
 * days unless the day falls in a break or is skipped, taking the block's sessions in turn. A block
 * ends once all its weeks' sessions are done, so a missed day pushes the rest back, as it does in
 * the app (a block's week is how many rounds of its sessions are done). The last block is the one
 * under way when the profile is built.
 */
final class TrainingPlan {

    /** A session done before the profile was built: which block, which week of it, which session. */
    record Done(LocalDate day, int block, int week, Persona.Session session) {}

    private final Persona persona;
    private final Persona.Training training;
    private final LocalDate origin;
    private final List<Done> past = new ArrayList<>();

    /** @param origin the day the profile was built: sessions before it are its history */
    TrainingPlan(Persona persona, LocalDate origin) {
        this.persona = persona;
        this.training = persona.training();
        this.origin = origin;
        if (training == null) {
            return;
        }
        List<Persona.Block> blocks = training.blocks();
        int block = 0;
        int turn = 0;
        for (LocalDate day = origin.minusDays(persona.historyDays()); day.isBefore(origin); day = day.plusDays(1)) {
            Persona.Block b = blocks.get(block);
            if (!trainsOn(day, b)) {
                continue;
            }
            int size = b.sessions().size();
            past.add(new Done(day, block, turn / size + 1, b.sessions().get(turn % size)));
            turn++;
            if (turn == b.weeks() * size) {
                if (block == blocks.size() - 1) {
                    break; // The block under way is done; the live feed starts it again.
                }
                block++;
                turn = 0;
            }
        }
    }

    /**
     * True when the blocks fit the history: the block under way started before the profile was
     * built and has at least a fortnight of sessions left.
     */
    boolean fits() {
        if (training == null) {
            return true;
        }
        Persona.Block current = training.current();
        long doneInCurrent = past.stream()
                .filter(d -> d.block() == training.blocks().size() - 1)
                .count();
        return doneInCurrent > 0
                && doneInCurrent + 2L * current.days().size()
                        <= (long) current.weeks() * current.sessions().size();
    }

    /** The session of the persona's plan with this name, from the latest block that has one. */
    java.util.Optional<Persona.Session> session(String name) {
        if (training == null) {
            return java.util.Optional.empty();
        }
        for (Persona.Block b : training.blocks().reversed()) {
            java.util.Optional<Persona.Session> found = b.session(name);
            if (found.isPresent()) {
                return found;
            }
        }
        return java.util.Optional.empty();
    }

    Persona persona() {
        return persona;
    }

    /** The sessions done before the profile was built, oldest first. */
    List<Done> past() {
        return past;
    }

    /** Whether they train on a day from the build day on, in the block under way. */
    boolean trainsLive(LocalDate day) {
        return training != null && !day.isBefore(origin) && trainsOn(day, training.current());
    }

    /**
     * When the day's session starts and ends: at the usual time for the history (as a training
     * history loads it), a little earlier or later for a live one.
     */
    Instant[] times(LocalDate day, ZoneId zone) {
        LocalTime start = LocalTime.parse(training.startTime() == null ? "18:00" : training.startTime());
        int minutes = training.sessionMinutes() <= 0 ? 60 : training.sessionMinutes();
        if (!day.isBefore(origin)) {
            Random random = dayRandom(day, 13);
            start = start.plusMinutes(random.nextInt(41) - 20);
            minutes += random.nextInt(21) - 10;
        }
        Instant from = day.atTime(start).atZone(zone).toInstant();
        return new Instant[] {from, from.plusSeconds(minutes * 60L)};
    }

    /** True for a lighter week. */
    boolean deload(int week) {
        return training.deloadEvery() > 0 && week % training.deloadEvery() == 0;
    }

    /** How many sets of a lift, in a week. */
    int sets(Persona.Lift lift, int week) {
        return deload(week) ? Math.max(1, lift.sets() - 1) : lift.sets();
    }

    /** The load for a lift in a week of its block: up a step a week, less in a lighter week. */
    BigDecimal load(Persona.Lift lift, int week) {
        double load = lift.start() + lift.step() * (week - 1);
        if (deload(week)) {
            load *= 0.9;
        }
        double increment = training.incrementOrDefault();
        double rounded = Math.max(increment, Math.round(load / increment) * increment);
        return BigDecimal.valueOf(rounded).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    /** The reps of a set: the top of the range on the first, a rep or two fewer as they tire. */
    static int reps(Persona.Lift lift, int set, Random random) {
        int reps = lift.repMax() - set - random.nextInt(2);
        return Math.max(Math.max(1, lift.repMin() - 1), reps);
    }

    private boolean trainsOn(LocalDate day, Persona.Block block) {
        if (!block.days().contains(day.getDayOfWeek())
                || persona.breakOn(day, origin).isPresent()) {
            return false;
        }
        return dayRandom(day, 7).nextDouble() >= training.missChance();
    }

    private Random dayRandom(LocalDate day, int salt) {
        return new Random(persona.seed() * 7_919L + day.toEpochDay() * 31 + salt);
    }
}
