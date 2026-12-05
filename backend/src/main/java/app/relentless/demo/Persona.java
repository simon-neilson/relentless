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
 * @param breaks days off everything, such as a sick week or a holiday: no training, fewer steps.
 *     What wasn't done stays missed (FR-TRN-45)
 * @param goalActions what happened to some goals after they were set, such as one paused
 * @param reminders their own reminders (FR-NOT-03)
 * @param quietHours when no reminder arrives (FR-NOT-04)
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
        Manager manager,
        List<Break> breaks,
        List<GoalAction> goalActions,
        List<Reminder> reminders,
        List<Quiet> quietHours) {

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

    List<Break> breaksOrEmpty() {
        return breaks == null ? List.of() : breaks;
    }

    List<GoalAction> goalActionsOrEmpty() {
        return goalActions == null ? List.of() : goalActions;
    }

    List<Reminder> remindersOrEmpty() {
        return reminders == null ? List.of() : reminders;
    }

    List<Quiet> quietHoursOrEmpty() {
        return quietHours == null ? List.of() : quietHours;
    }

    /** The break the day falls in, if any; {@code origin} is the day the profile was built. */
    java.util.Optional<Break> breakOn(java.time.LocalDate day, java.time.LocalDate origin) {
        long offset = java.time.temporal.ChronoUnit.DAYS.between(origin, day);
        return breaksOrEmpty().stream()
                .filter(b -> offset >= b.from() && offset < b.from() + b.days())
                .findFirst();
    }

    /**
     * @param sex MALE or FEMALE, or null
     * @param gymWeightUnit KG or LB, the unit they lift in; null for kilograms
     */
    record Profile(
            String preferredName,
            int ageYears,
            String sex,
            BigDecimal heightCm,
            String units,
            DayOfWeek weekStart,
            String gymWeightUnit) {}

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
     * @param heartRate the day's average heart rate, from which its low and high follow; null for none
     * @param floors a day's floors climbed; null for none
     * @param alsoCounting other apps that count the same steps, such as the phone's own, named
     *     beside the watch in each day's totals
     * @param readings everything else they record, each a Health Connect type by its registry key
     */
    record Device(
            String origin,
            String model,
            Trend steps,
            double weekendFactor,
            Trend sleepHours,
            String bedtime,
            Trend restingHeartRate,
            Weighing weight,
            Trend heartRate,
            Trend floors,
            List<String> alsoCounting,
            List<DeviceReading> readings) {

        List<String> alsoCountingOrEmpty() {
            return alsoCounting == null ? List.of() : alsoCounting;
        }

        List<DeviceReading> readingsOrEmpty() {
            return readings == null ? List.of() : readings;
        }
    }

    /**
     * A type a device records, such as heart rate variability or blood pressure.
     *
     * @param type the Health Connect type's key in the registry ({@code sync/health-connect-types.yml})
     * @param value its value, in the registry's unit; systolic for blood pressure
     * @param value2 diastolic, for blood pressure only
     * @param perWeek about how many days a week it's recorded
     * @param times the times of day it's recorded on such a day, local
     * @param model the device that records it; null for the watch
     */
    record DeviceReading(String type, Trend value, Trend value2, double perWeek, List<String> times, String model) {}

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
     * @param times when they usually eat; null for the usual times
     */
    record Food(
            double daysLogged,
            List<Meal> breakfast,
            List<Meal> lunch,
            List<Meal> dinner,
            List<Meal> snacks,
            Span snacksPerDay,
            Drinks drinks,
            MealTimes times) {}

    /** Usual local times for each meal; a snack takes the snack times in turn. */
    record MealTimes(String breakfast, String lunch, String dinner, List<String> snacks) {}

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
     * Their training blocks. The blocks run one after another from the start of their history, a
     * session on each of a block's days, taking its sessions in turn; a block ends once every
     * session of every week is done, so a missed day pushes the rest back. Those before the day the
     * profile is built are loaded as a training history would be. The last block is the one under
     * way: it carries on through the live feed, a session at a time as each one ends.
     *
     * @param missChance how likely a training day is skipped, 0 to 1
     * @param deloadEvery every so many weeks is a lighter week: less weight and a set fewer; 0 for none
     * @param watch true when the watch records each session too
     * @param increment the smallest step in weight they load, in their gym unit
     */
    record Training(
            String startTime,
            int sessionMinutes,
            List<Block> blocks,
            double missChance,
            int deloadEvery,
            boolean watch,
            double increment) {

        Block current() {
            return blocks.getLast();
        }

        double incrementOrDefault() {
            return increment > 0 ? increment : 2.5;
        }
    }

    /** @param days the days of the week sessions fall on, taking the sessions in turn */
    record Block(String name, int weeks, List<DayOfWeek> days, List<Session> sessions) {

        java.util.Optional<Session> session(String name) {
            return sessions.stream().filter(s -> s.name().equals(name)).findFirst();
        }
    }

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

    /**
     * Days off everything.
     *
     * @param from the first day, as days from the day the profile is built (negative: before it)
     * @param days how many days it lasts
     * @param stepsFactor their steps on those days, as a share of usual
     */
    record Break(int from, int days, double stepsFactor) {}

    /**
     * Something done to a goal after it was set, as the person would from its page (FR-GOAL-22).
     *
     * @param goal the goal's name
     * @param action such as PAUSE or RETIRE
     */
    record GoalAction(String goal, String action) {}

    /** One of their own reminders, at a local time on some days. */
    record Reminder(String name, List<DayOfWeek> days, String time) {}

    /** A quiet period, from {@code start} to {@code end} (overnight when end is earlier). */
    record Quiet(List<DayOfWeek> days, String start, String end) {}
}
