package app.relentless.demo;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoUsers;
import app.relentless.consent.ConsentApi;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.context.SectionTemplates;
import app.relentless.dataset.ProfileDataSetService;
import app.relentless.goals.GoalsApi;
import app.relentless.goals.GoalsService;
import app.relentless.goals.MilestoneService;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.sync.Hub;
import app.relentless.sync.SyncApi;
import app.relentless.sync.SyncIngestService;
import app.relentless.training.HistoryImportApi;
import app.relentless.training.HistoryImportService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Units;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Builds a demo account from a {@link Persona} (SPEC FR-ACC-12): a new account with the persona's
 * profile, consents and coach context, then weeks of made-up history running to now, put in through
 * the same services the app's own requests use, so it's stored exactly as real use would store it.
 *
 * <p>The persona's seed decides every figure, so a profile built twice looks the same. Only what has
 * happened by now is added: today has the morning's weigh-in and breakfast once the clock has passed
 * them, never the evening's.
 */
@Component
class DemoSeeder {

    private static final Pattern RELATIVE_DATE = Pattern.compile("^([+-]\\d{1,4})d$");
    private static final int ENTRIES_PER_SAVE = 100;
    private static final int RECORDS_PER_SYNC = 400;

    private final AppUserRepository users;
    private final DemoUsers demoUsers;
    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final ProfileDataSetService dataSets;
    private final EntryService entries;
    private final SyncIngestService sync;
    private final HistoryImportService training;
    private final GoalsService goals;
    private final MilestoneService milestones;
    private final JsonMapper json;
    private final Clock clock;
    private final SectionTemplates templates;

    DemoSeeder(
            AppUserRepository users,
            DemoUsers demoUsers,
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            ProfileDataSetService dataSets,
            EntryService entries,
            SyncIngestService sync,
            HistoryImportService training,
            GoalsService goals,
            MilestoneService milestones,
            JsonMapper json,
            Clock clock,
            SectionTemplates templates) {
        this.templates = templates;
        this.users = users;
        this.demoUsers = demoUsers;
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.dataSets = dataSets;
        this.entries = entries;
        this.sync = sync;
        this.training = training;
        this.goals = goals;
        this.milestones = milestones;
        this.json = json;
        this.clock = clock;
    }

    /**
     * What was built: the new account, the moment its made-up data runs to, and the day its trends
     * end on (the build day; the feed holds them steady after it).
     */
    record Built(UUID userId, Instant fedUntil, LocalDate origin) {}

    /** Makes a new demo account for the persona, in the timezone given, with its whole history to now. */
    @Transactional(propagation = Propagation.MANDATORY)
    Built build(Persona persona, String timezone) {
        ZoneId zone = ZoneId.of(timezone);
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, zone);

        UUID userId = UUID.randomUUID();
        demoUsers.madeDemo(userId);
        rowLevelSecurity.bindUser(userId);
        Persona.Profile profile = persona.profile();
        users.saveAndFlush(AppUser.demo(
                userId,
                timezone,
                profile.units() == null ? Units.METRIC : Units.valueOf(profile.units()),
                profile.weekStart() == null ? DayOfWeek.MONDAY : profile.weekStart()));

        agreeToEverything(userId);
        dataSets.load(userId, dataSet(persona, timezone, today));
        rowLevelSecurity.bindUser(userId);
        if (persona.training() != null) {
            training.load(userId, trainingFile(persona.training(), today, new Random(persona.seed())), false);
            rowLevelSecurity.bindUser(userId);
        }
        feed(userId, persona, zone, today, null, now);
        milestones(userId, persona, today);
        return new Built(userId, now, today);
    }

    /**
     * Adds what the persona's devices and logging would have sent between {@code from} (left out)
     * and {@code to} (included), as the phone would send it: the watch's day totals so far, the night's
     * sleep once it ends, weigh-ins, meals once they're eaten, and each source's sync marked as just
     * done, so connection health shows them connected. With no {@code from}, it's the whole history.
     *
     * <p>Each day's figures come from the seed and the date alone, so feeding a day in several pieces
     * gives the same day as feeding it once.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void feed(UUID userId, Persona persona, ZoneId zone, LocalDate origin, @Nullable Instant from, Instant to) {
        if (from != null && !to.isAfter(from)) {
            return;
        }
        rowLevelSecurity.bindUser(userId);
        History history = new History(persona, zone, origin, from, to);
        history.build();
        save(userId, history.entries);
        history.sync.forEach(batch -> {
            sync.ingest(userId, Hub.HEALTH_CONNECT, batch);
            rowLevelSecurity.bindUser(userId);
        });
        habits(userId, persona, zone, from, to);
    }

    /** The made-up person agrees to what a new account agrees to before it holds any health data. */
    private void agreeToEverything(UUID userId) {
        List<ConsentApi.ConsentDecision> decisions = new ArrayList<>();
        for (ConsentApi.ConsentStatus status : consents.get(userId).consents()) {
            if (List.of(ConsentKind.TERMS, ConsentKind.PRIVACY, ConsentKind.HEALTH_DATA, ConsentKind.AI_PROCESSING)
                    .contains(status.kind())) {
                decisions.add(new ConsentApi.ConsentDecision(
                        status.kind(), ConsentApi.ConsentAction.GRANT, status.currentVersion()));
            }
        }
        consents.record(userId, decisions);
        rowLevelSecurity.bindUser(userId);
    }

    /** The persona's profile and context as a profile data set, with its relative dates made real. */
    private JsonNode dataSet(Persona persona, String timezone, LocalDate today) {
        Persona.Profile p = persona.profile();
        ObjectNode file = json.createObjectNode();
        file.put("kind", ProfileDataSetService.FILE_KIND);
        file.put("formatVersion", ProfileDataSetService.FILE_VERSION);
        file.put("exportedAt", clock.instant().toString());
        ObjectNode profile = file.putObject("profile");
        profile.put("preferredName", p.preferredName());
        profile.put("timezone", timezone);
        profile.put("units", p.units() == null ? "METRIC" : p.units());
        profile.put("weekStart", (p.weekStart() == null ? DayOfWeek.MONDAY : p.weekStart()).name());
        profile.put("dob", today.minusYears(p.ageYears()).minusDays(97).toString());
        if (p.sex() != null) {
            profile.put("sex", p.sex());
        }
        if (p.heightCm() != null) {
            profile.put("heightCm", p.heightCm());
        }
        ArrayNode sections = json.createArrayNode();
        if (persona.sections() != null) {
            withDates(persona.sections(), today).forEach(section -> sections.add(withDefaults((ObjectNode) section)));
        }
        file.set("sections", sections);
        return file;
    }

    /** A section as the coach would start it: active, titled and scoped as its template is. */
    private ObjectNode withDefaults(ObjectNode section) {
        String type = section.path("type").asString();
        templates.find(type).ifPresent(template -> {
            if (!section.has("title")) {
                section.put("title", template.title());
            }
            if (!section.has("taskScope")) {
                ArrayNode tasks = section.putArray("taskScope");
                template.tasks().forEach(tasks::add);
            }
        });
        if (!section.has("title")) {
            section.put("title", type);
        }
        if (!section.has("status")) {
            section.put("status", "ACTIVE");
        }
        return section;
    }

    private JsonNode withDates(JsonNode node, LocalDate today) {
        if (node.isString()) {
            Matcher m = RELATIVE_DATE.matcher(node.asString());
            if (m.matches()) {
                return json.getNodeFactory()
                        .stringNode(today.plusDays(Integer.parseInt(m.group(1))).toString());
            }
            return node;
        }
        if (node.isArray()) {
            ArrayNode out = json.createArrayNode();
            node.forEach(child -> out.add(withDates(child, today)));
            return out;
        }
        if (node.isObject()) {
            ObjectNode out = json.createObjectNode();
            node.properties().forEach(e -> out.set(e.getKey(), withDates(e.getValue(), today)));
            return out;
        }
        return node;
    }

    private void save(UUID userId, List<EntryInput> all) {
        for (int i = 0; i < all.size(); i += ENTRIES_PER_SAVE) {
            entries.logBound(
                    userId,
                    all.subList(i, Math.min(all.size(), i + ENTRIES_PER_SAVE)),
                    ChangeMeta.of(ChangeOrigin.FORM).withDescription("Demo history"));
        }
    }

    /**
     * Ticks each habit goal on the days the persona keeps it, for the days that ended in the window
     * (at most the last 60 when it's the whole history).
     */
    private void habits(UUID userId, Persona persona, ZoneId zone, @Nullable Instant from, Instant to) {
        if (persona.habitsOrEmpty().isEmpty()) {
            return;
        }
        LocalDate today = LocalDate.ofInstant(to, zone);
        LocalDate first = from == null ? today.minusDays(60) : LocalDate.ofInstant(from, zone);
        Map<String, UUID> byName = goalIds(userId, today);
        for (int i = 0; i < persona.habitsOrEmpty().size(); i++) {
            Persona.Habit habit = persona.habitsOrEmpty().get(i);
            UUID goalId = byName.get(habit.goal());
            if (goalId == null) {
                throw new IllegalStateException("Demo persona " + persona.key() + " has no goal " + habit.goal());
            }
            for (LocalDate day = first; day.isBefore(today); day = day.plusDays(1)) {
                Instant ended = day.plusDays(1).atStartOfDay(zone).toInstant();
                boolean inWindow = (from == null || ended.isAfter(from)) && !ended.isAfter(to);
                Random random = new Random(persona.seed() * 31 + day.toEpochDay() * 7 + i);
                if (inWindow && random.nextDouble() < habit.chance()) {
                    goals.tick(userId, goalId, day, true);
                    rowLevelSecurity.bindUser(userId);
                }
            }
        }
    }

    /** Breaks each named goal into milestones with the app's own planner. */
    private void milestones(UUID userId, Persona persona, LocalDate today) {
        if (persona.milestonesOrEmpty().isEmpty()) {
            return;
        }
        Map<String, UUID> byName = goalIds(userId, today);
        for (String name : persona.milestonesOrEmpty()) {
            UUID goalId = byName.get(name);
            if (goalId == null) {
                throw new IllegalStateException("Demo persona " + persona.key() + " has no goal " + name);
            }
            GoalsApi.MilestonePlan plan =
                    milestones.plan(userId, new GoalsApi.MilestonePlanRequest(goalId, null, null, null, null, 4));
            if (plan.milestones().isEmpty()) {
                throw new IllegalStateException(
                        "Demo persona " + persona.key() + ": " + name + " can't be planned: " + plan.problem());
            }
            List<GoalsApi.MilestoneInput> steps =
                    plan.milestones().subList(0, plan.milestones().size() - 1);
            milestones.save(userId, goalId, new GoalsApi.SaveMilestonesRequest(steps, plan.due()));
            rowLevelSecurity.bindUser(userId);
        }
    }

    private Map<String, UUID> goalIds(UUID userId, LocalDate today) {
        rowLevelSecurity.bindUser(userId);
        Map<String, UUID> byName = new LinkedHashMap<>();
        goals.progressBound(userId, today).goals().forEach(g -> byName.put(g.name(), g.id()));
        return byName;
    }

    /**
     * The persona's past blocks as a training history file: blocks back to back, the last ending
     * yesterday, each session's sets at the week's load with a rep or two of give.
     */
    private static HistoryImportApi.HistoryImportFile trainingFile(
            Persona.Training plan, LocalDate today, Random random) {
        Map<String, HistoryImportApi.HistoryImportExercise> exercises = new LinkedHashMap<>();
        List<HistoryImportApi.HistoryImportBlock> blocks = new ArrayList<>();
        int totalWeeks = plan.blocks().stream().mapToInt(Persona.Block::weeks).sum();
        LocalDate blockStart = today.minusDays(1).minusWeeks(totalWeeks).plusDays(1);
        for (Persona.Block block : plan.blocks()) {
            List<HistoryImportApi.HistoryImportTemplate> templates = new ArrayList<>();
            for (Persona.Session session : block.sessions()) {
                List<HistoryImportApi.HistoryImportTemplateExercise> lifts = new ArrayList<>();
                for (Persona.Lift lift : session.exercises()) {
                    exercises.putIfAbsent(
                            lift.name(),
                            new HistoryImportApi.HistoryImportExercise(
                                    lift.name(), lift.catalogKey(), null, null, null, null, null, null, null, null));
                    lifts.add(new HistoryImportApi.HistoryImportTemplateExercise(
                            lift.name(), lift.sets(), lift.repMin(), lift.repMax(), 120, decimal(lift.start())));
                }
                templates.add(new HistoryImportApi.HistoryImportTemplate(session.name(), lifts));
            }
            List<HistoryImportApi.HistoryImportWorkout> workouts = new ArrayList<>();
            int turn = 0;
            LocalDate blockEnd = blockStart.plusWeeks(block.weeks());
            for (LocalDate day = blockStart; day.isBefore(blockEnd) && day.isBefore(today); day = day.plusDays(1)) {
                if (!block.days().contains(day.getDayOfWeek()) || random.nextDouble() < 0.08) {
                    continue;
                }
                int week = (int) (ChronoUnit.DAYS.between(blockStart, day) / 7) + 1;
                Persona.Session session =
                        block.sessions().get(turn++ % block.sessions().size());
                List<HistoryImportApi.HistoryImportWorkoutExercise> done = new ArrayList<>();
                for (Persona.Lift lift : session.exercises()) {
                    double load = lift.start() + lift.step() * (week - 1);
                    List<HistoryImportApi.HistoryImportSet> sets = new ArrayList<>();
                    for (int s = 0; s < lift.sets(); s++) {
                        int reps = lift.repMax() - s - random.nextInt(2);
                        sets.add(new HistoryImportApi.HistoryImportSet(
                                decimal(load), Math.max(lift.repMin() - 1, Math.max(1, reps))));
                    }
                    done.add(new HistoryImportApi.HistoryImportWorkoutExercise(lift.name(), sets));
                }
                workouts.add(new HistoryImportApi.HistoryImportWorkout(day, week, session.name(), null, done));
            }
            blocks.add(new HistoryImportApi.HistoryImportBlock(block.name(), block.weeks(), templates, workouts));
            blockStart = blockEnd;
        }
        return new HistoryImportApi.HistoryImportFile(
                List.copyOf(exercises.values()),
                blocks,
                plan.startTime(),
                plan.sessionMinutes() <= 0 ? 60 : plan.sessionMinutes(),
                null);
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    /**
     * The persona's days in a window: entries typed in, and what the phone syncs. Every day is made
     * whole from its own seed, then only what falls in the window is kept.
     */
    private static final class History {

        private static final int[] HOURLY_SHARE = {
            0, 0, 0, 0, 0, 0, 2, 6, 7, 6, 5, 6, 8, 7, 5, 5, 6, 8, 9, 7, 5, 3, 1, 0
        };
        private static final String CHANGE_TOKEN = "demo";

        private final Persona persona;
        private final ZoneId zone;
        private final LocalDate first;
        private final long span;
        private final @Nullable Instant from;
        private final Instant to;
        private final List<EntryInput> entries = new ArrayList<>();
        private final List<SyncApi.SyncBatchRequest> sync = new ArrayList<>();
        private final List<SyncApi.DeviceDayTotals> days = new ArrayList<>();
        private final List<SyncApi.MeasurementRecord> measurements = new ArrayList<>();
        private final List<SyncApi.SleepRecord> sleep = new ArrayList<>();
        private final List<SyncApi.ExerciseRecord> exercises = new ArrayList<>();
        private Random random = new Random();

        History(Persona persona, ZoneId zone, LocalDate origin, @Nullable Instant from, Instant to) {
            this.persona = persona;
            this.zone = zone;
            this.first = origin.minusDays(persona.historyDays());
            this.span = Math.max(1, persona.historyDays());
            this.from = from;
            this.to = to;
        }

        void build() {
            LocalDate start = from == null ? first : LocalDate.ofInstant(from, zone);
            LocalDate end = LocalDate.ofInstant(to, zone);
            for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
                random = new Random(persona.seed() * 1_000_003L + day.toEpochDay());
                double progress = Math.clamp((double) ChronoUnit.DAYS.between(first, day) / span, 0.0, 1.0);
                device(day, progress);
                readings(day, progress);
                food(day);
                activities(day);
            }
            flushSync();
        }

        /** True when the moment falls in the window: after {@code from}, up to {@code to}. */
        private boolean within(Instant at) {
            return (from == null || at.isAfter(from)) && !at.isAfter(to);
        }

        private Instant at(LocalDate day, LocalTime time) {
            return day.atTime(time).atZone(zone).toInstant();
        }

        private void device(LocalDate day, double progress) {
            Persona.Device d = persona.device();
            if (d == null) {
                return;
            }
            boolean weekend = day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (d.steps() != null) {
                steps(day, d, d.steps().on(progress, random) * (weekend ? d.weekendFactor() : 1.0));
            }
            if (d.sleepHours() != null) {
                LocalTime bed = LocalTime.parse(d.bedtime() == null ? "22:45" : d.bedtime())
                        .plusMinutes(Math.round(random.nextGaussian() * 25));
                double hours = Math.max(4.5, d.sleepHours().on(progress, random) + (weekend ? 0.4 : 0));
                Instant start = bed.isBefore(LocalTime.NOON) ? at(day, bed) : at(day.minusDays(1), bed);
                Instant end = start.plusSeconds(Math.round(hours * 3600));
                if (within(end)) {
                    sleep.add(new SyncApi.SleepRecord(
                            "demo-sleep-" + day, "1", start, end, stages(start, end), d.origin(), d.model()));
                }
            }
            if (d.restingHeartRate() != null) {
                double bpm = Math.round(d.restingHeartRate().on(progress, random));
                Instant at = at(day, LocalTime.of(7, 0));
                if (within(at)) {
                    measurements.add(new SyncApi.MeasurementRecord(
                            "restingHeartRate", "demo-rhr-" + day, "1", at, bpm, null, d.origin(), d.model()));
                }
            }
            Persona.Weighing w = d.weight();
            if (w != null) {
                LocalTime time = LocalTime.parse(w.time() == null ? "06:45" : w.time());
                boolean weighed = random.nextDouble() < w.perWeek() / 7.0;
                double kg = Math.round(w.kg().on(progress, random) * 10) / 10.0;
                if (weighed && within(at(day, time))) {
                    if (w.fromScale()) {
                        measurements.add(new SyncApi.MeasurementRecord(
                                "weight",
                                "demo-weight-" + day,
                                "1",
                                at(day, time),
                                kg,
                                null,
                                d.origin(),
                                "Smart scale"));
                    } else {
                        entries.add(measurement(day, time, "weight", kg));
                    }
                }
            }
        }

        /**
         * The day's step totals so far, for a day the window reaches: the whole day once it's over,
         * otherwise the hours up to the window's end.
         */
        private void steps(LocalDate day, Persona.Device d, double target) {
            int steps = (int) Math.max(600, Math.round(target));
            double[] shares = new double[24];
            for (int h = 0; h < 24; h++) {
                shares[h] = steps * HOURLY_SHARE[h] / 101.0 * (0.8 + random.nextDouble() * 0.4);
            }
            Instant dayStart = day.atStartOfDay(zone).toInstant();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            if (!dayStart.isBefore(to) || (from != null && !dayEnd.isAfter(from))) {
                return;
            }
            Instant asOf = dayEnd.isAfter(to) ? to : dayEnd.minusSeconds(60);
            ZonedDateTime cut = asOf.atZone(zone);
            boolean whole = !dayEnd.isAfter(to);
            Integer[] hours = new Integer[24];
            Arrays.fill(hours, 0);
            int sum = 0;
            for (int h = 0; h < 24; h++) {
                double share;
                if (whole || h < cut.getHour()) {
                    share = shares[h];
                } else if (h == cut.getHour()) {
                    share = shares[h] * cut.getMinute() / 60.0;
                } else {
                    share = 0;
                }
                hours[h] = (int) Math.round(share);
                sum += hours[h];
            }
            days.add(new SyncApi.DeviceDayTotals(
                    day,
                    asOf,
                    sum,
                    List.of(hours),
                    null,
                    (double) Math.round(sum * 0.045 + 60),
                    (double) Math.round(sum * 0.75),
                    null,
                    List.of(d.origin())));
        }

        /** A night in plain cycles of light, deep and REM sleep. */
        private static List<SyncApi.SleepStage> stages(Instant start, Instant end) {
            List<SyncApi.SleepStage> out = new ArrayList<>();
            String[] cycle = {"light", "deep", "light", "rem"};
            int[] minutes = {25, 30, 20, 20};
            Instant at = start;
            int i = 0;
            while (at.isBefore(end)) {
                Instant next = at.plusSeconds(minutes[i % 4] * 60L);
                if (next.isAfter(end)) {
                    next = end;
                }
                out.add(new SyncApi.SleepStage(cycle[i % 4], at, next));
                at = next;
                i++;
            }
            return out;
        }

        private void readings(LocalDate day, double progress) {
            long index = ChronoUnit.DAYS.between(first, day);
            for (Persona.Reading reading : persona.readingsOrEmpty()) {
                LocalTime time = LocalTime.parse(reading.time() == null ? "07:15" : reading.time());
                double value = Math.round(reading.value().on(progress, random) * 10) / 10.0;
                if (Math.floorMod(index, reading.everyDays()) == 0 && within(at(day, time))) {
                    entries.add(measurement(day, time, reading.typeKey(), value));
                }
            }
        }

        private void food(LocalDate day) {
            Persona.Food f = persona.food();
            if (f == null || random.nextDouble() >= f.daysLogged()) {
                return;
            }
            meal(day, "07:40", MealSlot.BREAKFAST, f.breakfast());
            meal(day, "12:50", MealSlot.LUNCH, f.lunch());
            meal(day, "19:10", MealSlot.DINNER, f.dinner());
            if (f.snacks() != null && f.snacksPerDay() != null) {
                int count = (int) Math.round(f.snacksPerDay().pick(random));
                for (int i = 0; i < count; i++) {
                    meal(day, i % 2 == 0 ? "15:30" : "10:30", MealSlot.SNACK, f.snacks());
                }
            }
            Persona.Drinks drinks = f.drinks();
            if (drinks != null && drinks.days().contains(day.getDayOfWeek())) {
                int count = (int) Math.round(drinks.perDay().pick(random));
                for (int i = 0; i < count; i++) {
                    meal(day, drinks.time() == null ? "18:30" : drinks.time(), MealSlot.SNACK, drinks.items());
                }
            }
        }

        private void meal(LocalDate day, String time, MealSlot slot, @Nullable List<Persona.Meal> options) {
            if (options == null || options.isEmpty()) {
                return;
            }
            LocalTime at =
                    LocalTime.parse(time).plusMinutes(random.nextInt(40) - 20).truncatedTo(ChronoUnit.MINUTES);
            Persona.Meal m = options.get(random.nextInt(options.size()));
            double scale = 0.9 + random.nextDouble() * 0.2;
            if (!within(at(day, at))) {
                return;
            }
            entries.add(new EntryInput(
                    EntryKind.FOOD,
                    day,
                    at,
                    m.name(),
                    null,
                    null,
                    null,
                    new FoodFields(
                            slot,
                            null,
                            null,
                            round(m.kcal() * scale),
                            round(m.proteinG() * scale),
                            round(m.carbsG() * scale),
                            round(m.fatG() * scale),
                            null,
                            null,
                            m.alcoholStd() == null ? null : BigDecimal.valueOf(m.alcoholStd()),
                            null),
                    null,
                    null));
        }

        private void activities(LocalDate day) {
            Persona.Device d = persona.device();
            for (Persona.Activity a : persona.activitiesOrEmpty()) {
                if (!a.days().contains(day.getDayOfWeek()) || random.nextDouble() >= a.chance()) {
                    continue;
                }
                LocalTime time = LocalTime.parse(a.time())
                        .plusMinutes(random.nextInt(30) - 15)
                        .truncatedTo(ChronoUnit.MINUTES);
                double minutes = Math.round(a.minutes().pick(random));
                Double km = a.distanceKm() == null
                        ? null
                        : Math.round(a.distanceKm().pick(random) * 10) / 10.0;
                Double kcal = a.activeKcal() == null
                        ? null
                        : (double) Math.round(a.activeKcal().pick(random));
                Instant start = at(day, time);
                Instant end = start.plusSeconds((long) (minutes * 60));
                if (!within(end)) {
                    continue;
                }
                if (a.fromWatch() && d != null) {
                    exercises.add(new SyncApi.ExerciseRecord(
                            "demo-" + a.word() + "-" + day,
                            "1",
                            start,
                            end,
                            a.exerciseType(),
                            a.title(),
                            kcal == null ? null : kcal + 70,
                            kcal,
                            km == null ? null : km * 1000,
                            null,
                            null,
                            null,
                            d.origin(),
                            d.model()));
                } else {
                    entries.add(new EntryInput(
                            EntryKind.ACTIVITY,
                            day,
                            time,
                            a.title(),
                            null,
                            null,
                            null,
                            null,
                            new ActivityFields(
                                    a.word(),
                                    BigDecimal.valueOf(minutes),
                                    null,
                                    km == null ? null : BigDecimal.valueOf(km),
                                    kcal == null ? null : BigDecimal.valueOf(kcal),
                                    null),
                            null));
                }
            }
        }

        private static EntryInput measurement(LocalDate day, LocalTime time, String typeKey, double value) {
            return new EntryInput(
                    EntryKind.MEASUREMENT,
                    day,
                    time,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    new MeasurementFields(typeKey, BigDecimal.valueOf(value), null, null, null, null));
        }

        /**
         * The phone's records in batches the sync takes, oldest first, then a last batch saying each
         * of the persona's sources read cleanly, which is what connection health shows.
         */
        private void flushSync() {
            int longest =
                    Math.max(days.size(), Math.max(measurements.size(), Math.max(sleep.size(), exercises.size())));
            for (int i = 0; i < longest; i += RECORDS_PER_SYNC) {
                sync.add(new SyncApi.SyncBatchRequest(
                        slice(days, i),
                        slice(exercises, i),
                        slice(measurements, i),
                        slice(sleep, i),
                        null,
                        null,
                        null,
                        null));
            }
            List<SyncApi.TypeReport> reports = reports();
            if (!reports.isEmpty()) {
                sync.add(new SyncApi.SyncBatchRequest(null, null, null, null, null, null, null, reports));
            }
        }

        private List<SyncApi.TypeReport> reports() {
            Persona.Device d = persona.device();
            if (d == null) {
                return List.of();
            }
            List<String> keys = new ArrayList<>();
            if (d.steps() != null) {
                keys.addAll(List.of("steps", "totalCalories", "activeCalories", "distance"));
            }
            if (persona.activitiesOrEmpty().stream().anyMatch(Persona.Activity::fromWatch)) {
                keys.add("exercise");
            }
            if (d.sleepHours() != null) {
                keys.add("sleep");
            }
            if (d.restingHeartRate() != null) {
                keys.add("restingHeartRate");
            }
            if (d.weight() != null && d.weight().fromScale()) {
                keys.add("weight");
            }
            return keys.stream()
                    .map(key -> new SyncApi.TypeReport(key, CHANGE_TOKEN, null))
                    .toList();
        }

        private static <T> List<T> slice(List<T> all, int from) {
            return from >= all.size() ? List.of() : all.subList(from, Math.min(all.size(), from + RECORDS_PER_SYNC));
        }

        private static BigDecimal round(double value) {
            return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
        }
    }
}
