package app.relentless.demo;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoUsers;
import app.relentless.consent.ConsentApi;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.context.SectionTemplates;
import app.relentless.dataset.ProfileDataSetService;
import app.relentless.goals.GoalLifecycle;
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
import app.relentless.reminders.RemindersApi;
import app.relentless.reminders.RemindersService;
import app.relentless.sync.Hub;
import app.relentless.sync.SyncApi;
import app.relentless.sync.SyncIngestService;
import app.relentless.sync.SyncStatusService;
import app.relentless.training.BlockApi;
import app.relentless.training.BlockService;
import app.relentless.training.HistoryImportApi;
import app.relentless.training.HistoryImportService;
import app.relentless.training.WorkoutApi;
import app.relentless.training.WorkoutService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Units;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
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
import java.util.Optional;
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
    private final WorkoutService workouts;
    private final BlockService blocks;
    private final SyncStatusService syncStatus;
    private final GoalLifecycle lifecycle;
    private final RemindersService reminders;

    @SuppressWarnings("checkstyle:ParameterNumber")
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
            SectionTemplates templates,
            WorkoutService workouts,
            BlockService blocks,
            SyncStatusService syncStatus,
            GoalLifecycle lifecycle,
            RemindersService reminders) {
        this.templates = templates;
        this.workouts = workouts;
        this.blocks = blocks;
        this.syncStatus = syncStatus;
        this.lifecycle = lifecycle;
        this.reminders = reminders;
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
            TrainingPlan plan = new TrainingPlan(persona, today);
            training.load(userId, trainingFile(persona, plan, new Random(persona.seed())), false);
            rowLevelSecurity.bindUser(userId);
            activateLatest(userId);
        }
        switchOn(userId, persona);
        feed(userId, persona, zone, today, null, now);
        milestones(userId, persona, today);
        goalActions(userId, persona, today);
        reminders(userId, persona, today);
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
        TrainingPlan plan = new TrainingPlan(persona, origin);
        History history = new History(persona, plan, zone, origin, from, to);
        history.build();
        save(userId, history.entries);
        history.gym.forEach(live -> train(userId, plan, live));
        history.sync.forEach(batch -> {
            sync.ingest(userId, Hub.HEALTH_CONNECT, batch);
            rowLevelSecurity.bindUser(userId);
        });
        habits(userId, persona, zone, from, to);
    }

    /**
     * The block under way, loaded as history like the rest, carries on: the last block made is
     * active again, as if the person were part-way through it.
     */
    private void activateLatest(UUID userId) {
        blocks.list(userId).blocks().stream()
                .filter(b -> b.startDate() != null)
                .max((a, b) -> a.startDate().compareTo(b.startDate()))
                .ifPresent(latest -> blocks.activate(userId, latest.id()));
        rowLevelSecurity.bindUser(userId);
    }

    /**
     * Logs a session they did, through the same services a live session uses: started at its time,
     * the next session of the block under way with each set at the plan's load, then finished. A
     * block that's done is started again, as a person carries on with a plan that works. Nothing
     * is logged while someone has a session of their own under way in the account.
     */
    private void train(UUID userId, TrainingPlan plan, Live live) {
        Instant start = live.start();
        Instant end = live.end();
        rowLevelSecurity.bindUser(userId);
        WorkoutApi.NextSession next = workouts.next(userId);
        if (next.activeWorkoutId() != null) {
            return;
        }
        if (next.sessionTemplateId() == null) {
            Optional<BlockApi.BlockItem> latest = blocks.list(userId).blocks().stream()
                    .filter(b -> b.startDate() != null)
                    .max((a, b) -> a.startDate().compareTo(b.startDate()));
            if (latest.isEmpty()) {
                return;
            }
            if (next.blockId() != null) {
                blocks.end(userId, next.blockId());
            }
            BlockApi.BlockItem copy =
                    blocks.copy(userId, latest.get().id(), new BlockApi.CopyBlockRequest(null, live.day()));
            blocks.activate(userId, copy.id());
            rowLevelSecurity.bindUser(userId);
            next = workouts.next(userId);
            if (next.sessionTemplateId() == null) {
                return;
            }
        }
        WorkoutApi.WorkoutView view = workouts.start(
                userId, new WorkoutApi.StartWorkoutRequest(null, next.sessionTemplateId(), null, null, start, null));
        int week = view.weekNo() == null ? 1 : view.weekNo();
        Optional<Persona.Session> planned = plan.session(view.name());
        Random random = new Random(start.getEpochSecond());
        WeightUnit unit = gymUnit(plan.persona());
        List<Persona.Lift> lifts = planned.map(Persona.Session::exercises).orElse(List.of());
        int total = 0;
        for (WorkoutApi.ExerciseView exercise : view.exercises()) {
            if (exercise.ord() < lifts.size()) {
                total += plan.sets(lifts.get(exercise.ord()), week);
            }
        }
        long gap = Math.max(60, Duration.between(start, end).getSeconds() / Math.max(1, total + 1));
        Instant at = start;
        for (WorkoutApi.ExerciseView exercise : view.exercises()) {
            if (exercise.ord() >= lifts.size()) {
                continue;
            }
            Persona.Lift lift = lifts.get(exercise.ord());
            for (int s = 0; s < plan.sets(lift, week); s++) {
                at = at.plusSeconds(gap);
                workouts.logSet(
                        userId,
                        view.id(),
                        new WorkoutApi.LogSetRequest(
                                null,
                                exercise.id(),
                                s + 1,
                                null,
                                plan.load(lift, week),
                                TrainingPlan.reps(lift, s, random),
                                null,
                                null,
                                at,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                unit,
                                null,
                                null));
            }
        }
        workouts.finish(userId, view.id(), new WorkoutApi.FinishWorkoutRequest(end, null));
        rowLevelSecurity.bindUser(userId);
    }

    /** A session done live: the day, and when it started and ended. */
    record Live(LocalDate day, Instant start, Instant end) {}

    private static @Nullable WeightUnit gymUnit(Persona persona) {
        String unit = persona.profile().gymWeightUnit();
        return unit == null ? null : WeightUnit.valueOf(unit);
    }

    /** Switches on the types their devices send that are off until a person turns them on. */
    private void switchOn(UUID userId, Persona persona) {
        if (persona.device() == null) {
            return;
        }
        for (Persona.DeviceReading reading : persona.device().readingsOrEmpty()) {
            syncStatus.updateType(userId, Hub.HEALTH_CONNECT, reading.type(), new SyncApi.UpdateSyncTypeRequest(true));
        }
        rowLevelSecurity.bindUser(userId);
    }

    /** Does to some goals what the person did after setting them, such as pausing one. */
    private void goalActions(UUID userId, Persona persona, LocalDate today) {
        if (persona.goalActionsOrEmpty().isEmpty()) {
            return;
        }
        Map<String, UUID> byName = goalIds(userId, today);
        for (Persona.GoalAction action : persona.goalActionsOrEmpty()) {
            UUID goalId = byName.get(action.goal());
            if (goalId == null) {
                throw new IllegalStateException("Demo persona " + persona.key() + " has no goal " + action.goal());
            }
            lifecycle.answer(
                    userId,
                    goalId,
                    new GoalsApi.GoalLifecycleRequest(GoalsApi.GoalAction.valueOf(action.action()), null, null, null));
            rowLevelSecurity.bindUser(userId);
        }
    }

    /** Their own reminders and quiet hours. */
    private void reminders(UUID userId, Persona persona, LocalDate today) {
        for (Persona.Reminder r : persona.remindersOrEmpty()) {
            LocalTime time = LocalTime.parse(r.time());
            reminders.create(
                    userId,
                    new RemindersApi.CustomReminderRequest(
                            null, r.name(), r.days(), time.getHour() * 60 + time.getMinute(), null, null),
                    today);
            rowLevelSecurity.bindUser(userId);
        }
        if (!persona.quietHoursOrEmpty().isEmpty()) {
            reminders.putQuietHours(
                    userId,
                    persona.quietHoursOrEmpty().stream()
                            .map(q -> new RemindersApi.QuietPeriodInput(q.days(), minutes(q.start()), minutes(q.end())))
                            .toList());
            rowLevelSecurity.bindUser(userId);
        }
    }

    private static int minutes(String time) {
        LocalTime t = LocalTime.parse(time);
        return t.getHour() * 60 + t.getMinute();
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
        if (p.gymWeightUnit() != null) {
            profile.put("gymWeightUnit", p.gymWeightUnit());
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
            List<LocalDate> kept = new ArrayList<>();
            for (LocalDate day = first; day.isBefore(today); day = day.plusDays(1)) {
                Instant ended = day.plusDays(1).atStartOfDay(zone).toInstant();
                boolean inWindow = (from == null || ended.isAfter(from)) && !ended.isAfter(to);
                Random random = new Random(persona.seed() * 31 + day.toEpochDay() * 7 + i);
                if (inWindow && random.nextDouble() < habit.chance()) {
                    kept.add(day);
                }
            }
            if (!kept.isEmpty()) {
                goals.tickDays(userId, goalId, kept);
                rowLevelSecurity.bindUser(userId);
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
     * The sessions done before the profile was built, block by block, as a training history file:
     * each set at the plan's load for its week, with a rep or two of give as they tire.
     */
    private static HistoryImportApi.HistoryImportFile trainingFile(Persona persona, TrainingPlan plan, Random random) {
        Persona.Training training = persona.training();
        WeightUnit unit = gymUnit(persona);
        Map<String, HistoryImportApi.HistoryImportExercise> exercises = new LinkedHashMap<>();
        List<HistoryImportApi.HistoryImportBlock> out = new ArrayList<>();
        for (int i = 0; i < training.blocks().size(); i++) {
            int index = i;
            List<TrainingPlan.Done> done =
                    plan.past().stream().filter(d -> d.block() == index).toList();
            if (done.isEmpty()) {
                continue;
            }
            Persona.Block block = training.blocks().get(i);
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
            for (TrainingPlan.Done d : done) {
                List<HistoryImportApi.HistoryImportWorkoutExercise> sets = new ArrayList<>();
                for (Persona.Lift lift : d.session().exercises()) {
                    List<HistoryImportApi.HistoryImportSet> lifted = new ArrayList<>();
                    for (int s = 0; s < plan.sets(lift, d.week()); s++) {
                        lifted.add(new HistoryImportApi.HistoryImportSet(
                                plan.load(lift, d.week()), TrainingPlan.reps(lift, s, random), unit));
                    }
                    sets.add(new HistoryImportApi.HistoryImportWorkoutExercise(lift.name(), lifted));
                }
                workouts.add(new HistoryImportApi.HistoryImportWorkout(
                        d.day(), d.week(), d.session().name(), null, sets));
            }
            out.add(new HistoryImportApi.HistoryImportBlock(block.name(), block.weeks(), templates, workouts));
        }
        return new HistoryImportApi.HistoryImportFile(
                List.copyOf(exercises.values()),
                out,
                training.startTime(),
                training.sessionMinutes() <= 0 ? 60 : training.sessionMinutes(),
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
        private final TrainingPlan plan;
        private final java.util.Set<LocalDate> trainedBefore;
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
        private final List<SyncApi.HeartRateDay> heartRates = new ArrayList<>();
        private final List<Live> gym = new ArrayList<>();
        private Random random = new Random();

        History(Persona persona, TrainingPlan plan, ZoneId zone, LocalDate origin, @Nullable Instant from, Instant to) {
            this.persona = persona;
            this.plan = plan;
            this.trainedBefore =
                    plan.past().stream().map(TrainingPlan.Done::day).collect(java.util.stream.Collectors.toSet());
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
                boolean off = persona.breakOn(day, origin()).isPresent();
                boolean trained = training(day);
                device(day, progress, off, trained);
                readings(day, progress);
                food(day);
                if (!off) {
                    activities(day);
                }
            }
            flushSync();
        }

        private LocalDate origin() {
            return first.plusDays(persona.historyDays());
        }

        /**
         * A gym session on the day, if they trained: one from the history the watch also recorded,
         * or one done live, to log once it has ended.
         */
        private boolean training(LocalDate day) {
            boolean before = trainedBefore.contains(day);
            boolean live = plan.trainsLive(day);
            if (!before && !live) {
                return false;
            }
            Instant[] times = plan.times(day, zone);
            if (!within(times[1])) {
                return true;
            }
            if (live) {
                gym.add(new Live(day, times[0], times[1]));
            }
            Persona.Device d = persona.device();
            if (d != null && persona.training().watch()) {
                Random r = new Random(persona.seed() * 17L + day.toEpochDay());
                double active = 220 + r.nextInt(180);
                exercises.add(new SyncApi.ExerciseRecord(
                        "demo-gym-" + day,
                        "1",
                        times[0],
                        times[1],
                        "STRENGTH_TRAINING",
                        "Strength training",
                        active + 90,
                        active,
                        null,
                        78 + r.nextInt(10),
                        112.0 + r.nextInt(18),
                        148 + r.nextInt(22),
                        d.origin(),
                        d.model()));
            }
            return true;
        }

        /** True when the moment falls in the window: after {@code from}, up to {@code to}. */
        private boolean within(Instant at) {
            return (from == null || at.isAfter(from)) && !at.isAfter(to);
        }

        private Instant at(LocalDate day, LocalTime time) {
            return day.atTime(time).atZone(zone).toInstant();
        }

        private void device(LocalDate day, double progress, boolean off, boolean trained) {
            Persona.Device d = persona.device();
            if (d == null) {
                return;
            }
            boolean weekend = day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY;
            double factor = persona.breakOn(day, origin())
                    .map(Persona.Break::stepsFactor)
                    .orElse(1.0);
            if (d.steps() != null) {
                double floors = d.floors() == null ? 0 : Math.max(0, d.floors().on(progress, random));
                steps(day, d, d.steps().on(progress, random) * (weekend ? d.weekendFactor() : 1.0) * factor, floors);
            }
            if (d.heartRate() != null) {
                heartRate(day, d.heartRate().on(progress, random), trained && !off);
            }
            for (Persona.DeviceReading reading : d.readingsOrEmpty()) {
                deviceReading(day, progress, d, reading);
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
        private void steps(LocalDate day, Persona.Device d, double target, double floorsTarget) {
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
            List<String> origins = new ArrayList<>();
            origins.add(d.origin());
            origins.addAll(d.alsoCountingOrEmpty());
            days.add(new SyncApi.DeviceDayTotals(
                    day,
                    asOf,
                    sum,
                    List.of(hours),
                    null,
                    (double) Math.round(sum * 0.045 + 60),
                    (double) Math.round(sum * 0.75),
                    floorsTarget <= 0 ? null : (double) Math.round(floorsTarget * sum / (double) steps),
                    origins));
        }

        /**
         * The day's heart rate so far, as the phone sums it up from the watch's samples: its low near
         * resting, its high from the hardest part of the day.
         */
        private void heartRate(LocalDate day, double average, boolean trained) {
            int low = (int) Math.round(average - 16 - random.nextDouble() * 6);
            int high = (int) Math.round(average + 38 + random.nextDouble() * 22 + (trained ? 40 : 0));
            Instant dayStart = day.atStartOfDay(zone).toInstant();
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            if (!dayStart.isBefore(to) || (from != null && !dayEnd.isAfter(from))) {
                return;
            }
            Instant last = dayEnd.isAfter(to) ? to : dayEnd.minusSeconds(60);
            int samples = (int) Math.max(1, Duration.between(dayStart, last).toMinutes());
            heartRates.add(new SyncApi.HeartRateDay(
                    day, Math.max(30, low), (double) Math.round(average), Math.min(220, high), samples, last));
        }

        /** Another type the devices record, on about so many days a week, at its times. */
        private void deviceReading(LocalDate day, double progress, Persona.Device d, Persona.DeviceReading reading) {
            boolean recorded = random.nextDouble() < reading.perWeek() / 7.0;
            List<String> times =
                    reading.times() == null || reading.times().isEmpty() ? List.of("07:00") : reading.times();
            for (int i = 0; i < times.size(); i++) {
                double value = Math.round(reading.value().on(progress, random) * 10) / 10.0;
                Double value2 = reading.value2() == null
                        ? null
                        : (double) Math.round(reading.value2().on(progress, random));
                LocalTime time = LocalTime.parse(times.get(i)).plusMinutes(random.nextInt(21) - 10);
                Instant at = at(day, time);
                if (recorded && within(at)) {
                    measurements.add(new SyncApi.MeasurementRecord(
                            reading.type(),
                            "demo-" + reading.type() + "-" + day + "-" + i,
                            "1",
                            at,
                            value,
                            value2,
                            d.origin(),
                            reading.model() == null ? d.model() : reading.model()));
                }
            }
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
            Persona.MealTimes times = f.times();
            meal(
                    day,
                    times == null || times.breakfast() == null ? "07:40" : times.breakfast(),
                    MealSlot.BREAKFAST,
                    f.breakfast());
            meal(day, times == null || times.lunch() == null ? "12:50" : times.lunch(), MealSlot.LUNCH, f.lunch());
            meal(day, times == null || times.dinner() == null ? "19:10" : times.dinner(), MealSlot.DINNER, f.dinner());
            List<String> snackTimes =
                    times == null || times.snacks() == null || times.snacks().isEmpty()
                            ? List.of("15:30", "10:30")
                            : times.snacks();
            if (f.snacks() != null && f.snacksPerDay() != null) {
                int count = (int) Math.round(f.snacksPerDay().pick(random));
                for (int i = 0; i < count; i++) {
                    meal(day, snackTimes.get(i % snackTimes.size()), MealSlot.SNACK, f.snacks());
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
            int longest = Math.max(
                    Math.max(days.size(), heartRates.size()),
                    Math.max(measurements.size(), Math.max(sleep.size(), exercises.size())));
            for (int i = 0; i < longest; i += RECORDS_PER_SYNC) {
                sync.add(new SyncApi.SyncBatchRequest(
                        slice(days, i),
                        slice(exercises, i),
                        slice(measurements, i),
                        slice(sleep, i),
                        slice(heartRates, i),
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
            if (d.floors() != null) {
                keys.add("floors");
            }
            if (d.heartRate() != null) {
                keys.add("heartRate");
            }
            if (persona.activitiesOrEmpty().stream().anyMatch(Persona.Activity::fromWatch)
                    || (persona.training() != null && persona.training().watch())) {
                keys.add("exercise");
            }
            d.readingsOrEmpty().stream()
                    .map(Persona.DeviceReading::type)
                    .distinct()
                    .forEach(keys::add);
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
