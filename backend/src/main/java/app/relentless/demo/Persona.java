package app.relentless.demo;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * A made-up person a demo profile is built from (SPEC FR-ACC-12), read from {@code
 * resources/demo/personas/*.json}. It says what kind of person they are and what their days look
 * like; {@link DemoSeeder} turns that into weeks of history running to today, the same way each time
 * (the seed decides every figure). Nothing in it, or made from it, is anyone's real data.
 *
 * <p>Code knows only these shapes, never a particular person, goal or session type: a persona is
 * data, and more can be added without a code change.
 *
 * @param key a slug that never changes; it names the demo profile made from this file
 * @param name what the chooser calls them, such as "Ava, 38"
 * @param summary one line on who they are and what they show
 * @param position where they sit in the chooser
 * @param seed decides every made-up figure
 * @param historyDays how far back their history goes
 * @param sections their coach context and goals, in the profile data set's section shape. A date
 *     written {@code "+70d"} or {@code "-14d"} is that many days from the day it's built.
 * @param manager set for a demo manager (FR-SHR-13): the role, and the other personas sharing with
 *     them; null for everyone else
 */
record Persona(
        String key,
        String name,
        String summary,
        int position,
        long seed,
        int historyDays,
        Profile profile,
        JsonNode sections,
        Device device,
        Food food,
        List<Reading> readings,
        List<Activity> activities,
        Training training,
        List<String> milestones,
        List<Habit> habits,
        Manager manager) {

    List<Reading> readingsOrEmpty() {
        return readings == null ? List.of() : readings;
    }

    List<Activity> activitiesOrEmpty() {
        return activities == null ? List.of() : activities;
    }

    List<String> milestonesOrEmpty() {
        return milestones == null ? List.of() : milestones;
    }

    List<Habit> habitsOrEmpty() {
        return habits == null ? List.of() : habits;
    }

    /** @param sex MALE or FEMALE, or null */
    record Profile(
            String preferredName, int ageYears, String sex, BigDecimal heightCm, String units, DayOfWeek weekStart) {}

    /**
     * A figure that drifts in a straight line from {@code start} (the first day) to {@code end}
     * (today), with day-to-day noise of about {@code noise} either way.
     */
    record Trend(double start, double end, double noise) {

        double on(double progress, java.util.Random random) {
            return start + (end - start) * progress + random.nextGaussian() * noise;
        }
    }

    /** A whole number between {@code min} and {@code max}, both included. */
    record Span(double min, double max) {

        double pick(java.util.Random random) {
            return min + random.nextDouble() * (max - min);
        }
    }

    /**
     * What their watch, phone and scale record, sent the way the phone sends Health Connect's data.
     *
     * @param origin the app the records come from
     * @param model the device's model, as shown beside each source
     * @param steps a day's steps; weekends are {@code weekendFactor} times a weekday
     * @param sleepHours a night's sleep, with {@code bedtime} as the usual time to bed
     * @param restingHeartRate the morning's resting heart rate; null for none
     * @param weight weigh-ins from a smart scale; null for none
     */
    record Device(
            String origin,
            String model,
            Trend steps,
            double weekendFactor,
            Trend sleepHours,
            String bedtime,
            Trend restingHeartRate,
            Weighing weight) {}

    /**
     * @param perWeek about how many mornings a week they weigh in
     * @param fromScale true when a smart scale sends it, false when it's typed in
     * @param time the usual time, local
     */
    record Weighing(Trend kg, double perWeek, boolean fromScale, String time) {}

    /** A measurement typed in by hand every so many days, such as a waist. */
    record Reading(String typeKey, Trend value, int everyDays, String time) {}

    /**
     * Food they log. On a logged day they have one of each meal and a few snacks.
     *
     * @param daysLogged the share of days they log, 0 to 1
     */
    record Food(
            double daysLogged,
            List<Meal> breakfast,
            List<Meal> lunch,
            List<Meal> dinner,
            List<Meal> snacks,
            Span snacksPerDay,
            Drinks drinks) {}

    /** @param alcoholStd standard drinks, for a drink */
    record Meal(String name, double kcal, double proteinG, double carbsG, double fatG, Double alcoholStd) {}

    /** Drinks on some days of the week. */
    record Drinks(List<Meal> items, List<DayOfWeek> days, Span perDay, String time) {}

    /**
     * A regular activity, such as a run or a lesson. Its word is what makes it a session of a type
     * (the session types' aliases), so it lands in its category as anything logged would.
     *
     * @param word the activity's word, such as an alias of a session type
     * @param fromWatch true when the watch records it (Health Connect's {@code exerciseType}); false
     *     when it's logged by hand
     * @param exerciseType for the watch: Health Connect's exercise type
     * @param chance how likely it happens on one of its days, 0 to 1
     * @param distanceKm null for an activity with no distance
     * @param activeKcal null for one that burns nothing worth counting
     */
    record Activity(
            String word,
            String title,
            boolean fromWatch,
            String exerciseType,
            List<DayOfWeek> days,
            double chance,
            String time,
            Span minutes,
            Span distanceKm,
            Span activeKcal) {}

    /**
     * Past training blocks, loaded as a training history would be. Blocks run one after another and
     * the last ends the day before the profile is built.
     */
    record Training(String startTime, int sessionMinutes, List<Block> blocks) {}

    /** @param days the days of the week sessions fall on, taking the sessions in turn */
    record Block(String name, int weeks, List<DayOfWeek> days, List<Session> sessions) {}

    record Session(String name, List<Lift> exercises) {}

    /**
     * @param catalogKey a starter exercise's key
     * @param start the first week's load; it rises by {@code step} every week
     */
    record Lift(String catalogKey, String name, int sets, int repMin, int repMax, double start, double step) {}

    /** A habit goal, by name, and how often it's ticked. */
    record Habit(String goal, double chance) {}

    /**
     * A demo manager (FR-SHR-13): what people see of them, and the other demo personas who share
     * with them. Only demo accounts can be linked this way.
     *
     * @param title such as a personal trainer, as people see it
     * @param people who shares with them, and what
     */
    record Manager(String title, List<Sharer> people) {

        List<Sharer> peopleOrEmpty() {
            return people == null ? List.of() : people;
        }
    }

    /**
     * A persona sharing with a demo manager.
     *
     * @param persona the sharer's persona key
     * @param categories the session category keys they share; one they don't have is left out
     * @param body whether they share body measurements
     */
    record Sharer(String persona, List<String> categories, boolean body) {}
}
