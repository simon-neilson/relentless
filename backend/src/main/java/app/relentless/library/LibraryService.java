package app.relentless.library;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.library.LibraryApi.ActivityItemInput;
import app.relentless.library.LibraryApi.ActivityItemView;
import app.relentless.library.LibraryApi.FoodItemInput;
import app.relentless.library.LibraryApi.FoodItemView;
import app.relentless.library.LibraryApi.MealItem;
import app.relentless.library.LibraryApi.MealTemplateInput;
import app.relentless.library.LibraryApi.MealTemplateView;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The personal food and activity libraries (FR-FOOD-05, FR-ACT-04). Library items hold numbers per
 * unit, so any quantity scales in code (P2), and tapping one logs it with no AI call (FR-FOOD-09).
 */
@Service
public class LibraryService {

    private static final int MAX_ITEMS = 1000;
    private static final int SUGGEST_AFTER = 3;
    private static final int SUGGEST_DAYS = 60;
    /** A measurement logged this many times in the last {@link #MEASURE_CHIP_DAYS} days gets a chip. */
    private static final int MEASURE_CHIP_AFTER = 3;

    private static final int MEASURE_CHIP_DAYS = 14;
    /** How far back earlier entries of a food just saved are linked to it. */
    private static final int LINK_DAYS = 365;

    private final FoodItemRepository foods;
    private final MealTemplateRepository meals;
    private final ActivityItemRepository activities;
    private final EntryService entries;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final Clock clock;

    LibraryService(
            FoodItemRepository foods,
            MealTemplateRepository meals,
            ActivityItemRepository activities,
            EntryService entries,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            Clock clock) {
        this.foods = foods;
        this.meals = meals;
        this.activities = activities;
        this.entries = entries;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.clock = clock;
    }

    // --- Foods ---

    @Transactional(readOnly = true)
    public LibraryApi.FoodsResponse foods(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new LibraryApi.FoodsResponse(
                foods.listed(userId).stream().map(this::view).toList());
    }

    @Transactional
    public FoodItemView createFood(UUID userId, FoodItemInput input) {
        rowLevelSecurity.bindUser(userId);
        return saveFoodBound(userId, input);
    }

    /** Saves a food to the library, for Claude's {@code save_food_to_library} tool too. */
    @Transactional(propagation = Propagation.MANDATORY)
    public FoodItemView saveFoodBound(UUID userId, FoodItemInput input) {
        if (foods.listed(userId).size() >= MAX_ITEMS) {
            throw Problems.conflict("The library holds at most " + MAX_ITEMS + " foods.");
        }
        return view(foods.saveAndFlush(new FoodItem(UUID.randomUUID(), userId, input)));
    }

    /**
     * Saves a logged food to the library (FR-FOOD-05): its numbers worked out per 100 g, per 100
     * ml, per piece or per serving from the amount logged, under its name without that amount. A
     * food already saved under that name is used instead of a second one. Then this entry and the
     * earlier entries of the same food, in an amount that scales against it, are linked to it, as
     * one change that can be undone; their numbers stay as they are.
     */
    @Transactional
    public LibraryApi.FoodSavedFromEntry saveFromEntry(UUID userId, UUID entryId, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        EntriesApi.Entry entry = entries.getBound(userId, entryId);
        if (entry.kind() != EntryKind.FOOD || entry.food() == null) {
            throw Problems.badRequest("Only food can be saved to your foods.");
        }
        if (entry.deleted()) {
            throw Problems.conflict("That entry has been deleted. Restore it first.");
        }
        FoodItemInput input = perBasis(entry);
        String key = Library.normalise(input.name());
        Optional<FoodItem> known = foods.listed(userId).stream()
                .filter(f -> key.equals(Library.normalise(f.getName()))
                        || f.getAliases().stream().anyMatch(a -> key.equals(Library.normalise(a))))
                .findFirst();
        if (known.isEmpty() && entry.food().foodItemId() != null) {
            known = foods.findByIdAndUserId(entry.food().foodItemId(), userId).filter(f -> f.getArchivedAt() == null);
        }
        FoodItemView food = known.map(this::view).orElseGet(() -> saveFoodBound(userId, input));
        LocalDate today = entries.currentDay(userId);
        Map<UUID, EntriesApi.EntryPatch> links = new LinkedHashMap<>();
        Stream.concat(
                        Stream.of(entry),
                        entries
                                .entriesBound(userId, today.minusDays(LINK_DAYS), today, Set.of(EntryKind.FOOD), false)
                                .stream())
                .filter(e -> e.food() != null && e.food().foodItemId() == null && !e.deleted())
                .filter(e -> key.equals(Library.normalise(Library.foodName(
                        e.description(), e.food().quantity(), e.food().unit()))))
                .filter(e ->
                        Library.fits(food.basis(), e.food().quantity(), e.food().unit()))
                .forEach(e -> links.putIfAbsent(e.id(), linkTo(food.id())));
        if (!links.isEmpty()) {
            entries.updateBound(
                    userId,
                    links,
                    ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey)
                            .withDescription("Linked " + links.size() + " " + (links.size() == 1 ? "entry" : "entries")
                                    + " to " + food.name()));
        }
        return new LibraryApi.FoodSavedFromEntry(food, known.isEmpty(), links.size());
    }

    /** A patch that only points a food entry at a library food. */
    private static EntriesApi.EntryPatch linkTo(UUID foodItemId) {
        return new EntriesApi.EntryPatch(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new EntriesApi.FoodFields(null, null, null, null, null, null, null, null, null, null, foodItemId),
                null,
                null);
    }

    /**
     * A logged food as a library food: its name without the amount, and its numbers per 100 g, per
     * 100 ml, per one of its count unit or per serving, so any later amount scales in code (P2).
     */
    static FoodItemInput perBasis(EntriesApi.Entry entry) {
        EntriesApi.FoodFields f = entry.food();
        if (f.kcal() == null) {
            throw Problems.badRequest("That entry has no calories to save.");
        }
        FoodBasis basis = Library.basisFor(f.quantity(), f.unit());
        BigDecimal per = basis == FoodBasis.PER_SERVING
                        && (f.quantity() == null || f.quantity().signum() <= 0)
                ? BigDecimal.ONE
                : Library.factor(basis, f.quantity(), f.unit());
        String name = Library.foodName(entry.description(), f.quantity(), f.unit());
        if (name.length() > 120) {
            name = name.substring(0, 120).strip();
        }
        String unit = f.unit() == null ? "" : f.unit().strip();
        String servingNote = basis == FoodBasis.PER_PIECE && !unit.isEmpty() ? "1 " + unit : null;
        return new FoodItemInput(
                name,
                List.of(),
                basis,
                servingNote,
                // The amount logged is its standard serve (D76).
                Library.measured(basis, f.quantity(), f.unit()),
                perUnit(f.kcal(), per, 1),
                perUnit(f.proteinG(), per, 1),
                perUnit(f.carbsG(), per, 1),
                perUnit(f.fatG(), per, 1),
                perUnit(f.sugarG(), per, 1),
                perUnit(f.fibreG(), per, 1),
                perUnit(f.alcoholStd(), per, 2),
                entry.provenance() == Provenance.PRECISE ? Provenance.PRECISE : Provenance.ESTIMATED,
                null);
    }

    private static BigDecimal perUnit(BigDecimal value, BigDecimal per, int scale) {
        return value == null ? null : value.divide(per, scale, RoundingMode.HALF_UP);
    }

    @Transactional
    public FoodItemView updateFood(UUID userId, UUID id, FoodItemInput input) {
        rowLevelSecurity.bindUser(userId);
        FoodItem item = food(userId, id);
        Problems.requireVersion(item.getVersion(), input.expectedVersion());
        item.set(input);
        foods.flush();
        return view(item);
    }

    /** Archives a food: entries logged from it keep their numbers. */
    @Transactional
    public void archiveFood(UUID userId, UUID id, @Nullable Long expectedVersion) {
        rowLevelSecurity.bindUser(userId);
        FoodItem item = food(userId, id);
        Problems.requireVersion(item.getVersion(), expectedVersion);
        item.setArchivedAt(clock.instant());
    }

    @Transactional
    public EntriesApi.ChangeResult logFood(
            UUID userId, UUID id, LibraryApi.LogFoodRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        LocalDate day = request.occurredOn() == null ? entries.currentDay(userId) : request.occurredOn();
        EntryInput input =
                foodEntry(userId, id, request.quantity(), request.unit(), day, request.time(), request.mealSlot());
        learnServe(food(userId, id), request.quantity(), request.unit());
        return entries.logBound(userId, List.of(input), ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey));
    }

    /**
     * A food per 100 g or per 100 ml with no standard serve takes the first amount logged from its
     * chip as one, so its chip adds serves from then on (D76).
     */
    private static void learnServe(FoodItem item, BigDecimal quantity, String unit) {
        if (item.getServeSize() != null || Library.isServing(unit)) {
            return;
        }
        BigDecimal measured = Library.measured(item.getBasis(), quantity, unit);
        if (measured != null && measured.signum() > 0 && measured.compareTo(BigDecimal.valueOf(10_000)) <= 0) {
            item.setServeSize(measured);
        }
    }

    /**
     * Each library food's latest entry on a day, for the chips' counts (FR-FOOD-05, D76). Foods
     * archived since aren't listed.
     */
    @Transactional(readOnly = true)
    public LibraryApi.FoodsOnDayResponse foodsOnDay(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        LocalDate day = date == null ? entries.currentDay(userId) : date;
        Map<UUID, FoodItem> listed =
                foods.listed(userId).stream().collect(Collectors.toMap(FoodItem::getId, f -> f, (a, b) -> a));
        Map<UUID, EntriesApi.Entry> latest = new LinkedHashMap<>();
        for (EntriesApi.Entry e : entries.entriesBound(userId, day, day, Set.of(EntryKind.FOOD), false)) {
            if (e.food() == null
                    || e.food().foodItemId() == null
                    || !listed.containsKey(e.food().foodItemId())) {
                continue;
            }
            latest.merge(e.food().foodItemId(), e, (a, b) -> b.createdAt().isAfter(a.createdAt()) ? b : a);
        }
        List<LibraryApi.FoodOnDay> out = latest.values().stream()
                .map(e -> new LibraryApi.FoodOnDay(
                        e.food().foodItemId(),
                        e.id(),
                        serves(listed.get(e.food().foodItemId()), e.food()),
                        e.food().quantity(),
                        e.food().unit(),
                        e.food().kcal()))
                .toList();
        return new LibraryApi.FoodsOnDayResponse(day, out);
    }

    /**
     * A tap on a food's chip (D76): one serve more on the day's entry of it, or one serve logged
     * when there's none yet. One entry per food a day, so the day reads "2 × Latte", not two lines.
     */
    @Transactional
    public EntriesApi.ChangeResult tapFood(
            UUID userId, UUID id, LibraryApi.LogFoodRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        LocalDate day = request.occurredOn() == null ? entries.currentDay(userId) : request.occurredOn();
        Optional<EntriesApi.Entry> existing = dayEntry(userId, id, day);
        if (existing.isEmpty()) {
            return logFood(
                    userId,
                    id,
                    new LibraryApi.LogFoodRequest(day, request.time(), null, null, request.mealSlot()),
                    idempotencyKey);
        }
        FoodItem item = food(userId, id);
        BigDecimal serves = serves(item, existing.get().food());
        if (serves == null) {
            throw Problems.badRequest("That entry isn't in serves. Set how much instead.");
        }
        return setEntry(
                userId,
                id,
                existing.get(),
                serves.add(BigDecimal.ONE),
                servesUnit(item, existing.get()),
                idempotencyKey);
    }

    /**
     * Sets how much of a food the day holds (D76): its entry that day changed to the amount, in
     * serves or in its unit, or logged when there's none yet.
     */
    @Transactional
    public EntriesApi.ChangeResult setFoodOnDay(
            UUID userId, UUID id, LibraryApi.LogFoodRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        if (request.quantity() == null) {
            throw Problems.badRequest("Say how much.");
        }
        LocalDate day = request.occurredOn() == null ? entries.currentDay(userId) : request.occurredOn();
        Optional<EntriesApi.Entry> existing = dayEntry(userId, id, day);
        if (existing.isEmpty()) {
            return logFood(userId, id, request, idempotencyKey);
        }
        FoodItem item = food(userId, id);
        String unit = request.unit() == null || Library.isServing(request.unit())
                ? servesUnit(item, existing.get())
                : request.unit();
        learnServe(item, request.quantity(), request.unit());
        return setEntry(userId, id, existing.get(), request.quantity(), unit, idempotencyKey);
    }

    private EntriesApi.ChangeResult setEntry(
            UUID userId, UUID id, EntriesApi.Entry entry, BigDecimal quantity, String unit, String idempotencyKey) {
        EntryInput scaled = foodEntry(
                userId,
                id,
                quantity,
                unit,
                entry.occurredOn(),
                entry.time(),
                entry.food().mealSlot());
        EntriesApi.EntryPatch patch = new EntriesApi.EntryPatch(
                null, null, null, scaled.description(), null, null, null, scaled.food(), null, null);
        return entries.updateBound(
                userId,
                Map.of(entry.id(), patch),
                ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey).withDescription(scaled.description()));
    }

    /** The day's latest entry logged from a library food. */
    private Optional<EntriesApi.Entry> dayEntry(UUID userId, UUID id, LocalDate day) {
        return entries.entriesBound(userId, day, day, Set.of(EntryKind.FOOD), false).stream()
                .filter(e -> e.food() != null && id.equals(e.food().foodItemId()))
                .max(Comparator.comparing(EntriesApi.Entry::createdAt));
    }

    /** The unit serves are set in: "serve" for a food measured by weight or volume, else its count unit. */
    private static String servesUnit(FoodItem item, EntriesApi.Entry entry) {
        return switch (item.getBasis()) {
            case PER_100G, PER_100ML -> "serve";
            case PER_PIECE, PER_SERVING -> entry.food().unit();
        };
    }

    /**
     * How many serves an entry of a food is: its count for a food per piece or serving, or its
     * amount over the serve for one measured by weight or volume. Null when it can't be counted so.
     */
    static BigDecimal serves(FoodItem item, EntriesApi.FoodFields f) {
        if (item == null || f == null) {
            return null;
        }
        BigDecimal quantity = f.quantity() == null ? BigDecimal.ONE : f.quantity();
        return switch (item.getBasis()) {
            case PER_PIECE, PER_SERVING -> quantity;
            case PER_100G, PER_100ML -> {
                if (item.getServeSize() == null || item.getServeSize().signum() <= 0) {
                    yield null;
                }
                try {
                    BigDecimal measured = Library.measured(item.getBasis(), quantity, f.unit());
                    yield measured.divide(item.getServeSize(), 2, RoundingMode.HALF_UP)
                            .stripTrailingZeros();
                } catch (RuntimeException e) {
                    yield null;
                }
            }
        };
    }

    /**
     * An entry for a quantity of a library food, its numbers scaled in code. Counts as a use, for
     * ordering the chips.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EntryInput foodEntry(
            UUID userId, UUID id, BigDecimal quantity, String unit, LocalDate day, LocalTime time, MealSlot slot) {
        FoodItem item = food(userId, id);
        if (item.getArchivedAt() != null) {
            throw Problems.badRequest("That library food is archived.");
        }
        String description;
        if (item.getServeSize() != null && (quantity == null || Library.isServing(unit))) {
            // Standard serves are logged as their weight or volume, so the entry scales and edits
            // like any other (D76).
            BigDecimal serves = quantity == null ? BigDecimal.ONE : quantity;
            description = serves.compareTo(BigDecimal.ONE) == 0
                    ? item.getName()
                    : Library.plain(serves) + " × " + item.getName();
            quantity = serves.multiply(item.getServeSize()).setScale(1, RoundingMode.HALF_UP);
            unit = servingUnit(item.getBasis());
        } else {
            description = describe(item, quantity, unit);
        }
        BigDecimal factor = Library.factor(item.getBasis(), quantity, unit);
        item.used(clock.instant());
        return new EntryInput(
                EntryKind.FOOD,
                day,
                time,
                description,
                item.getProvenance(),
                item.getProvenance() == Provenance.PRECISE ? BigDecimal.ONE : new BigDecimal("0.80"),
                List.of(),
                new EntriesApi.FoodFields(
                        slot,
                        quantity == null ? BigDecimal.ONE : quantity,
                        quantity == null ? servingUnit(item.getBasis()) : unitOrDefault(item.getBasis(), unit),
                        Library.times(item.getKcal(), factor, 1),
                        Library.times(item.getProteinG(), factor, 1),
                        Library.times(item.getCarbsG(), factor, 1),
                        Library.times(item.getFatG(), factor, 1),
                        Library.times(item.getSugarG(), factor, 1),
                        Library.times(item.getFibreG(), factor, 1),
                        Library.times(item.getAlcoholStd(), factor, 2),
                        item.getId()),
                null,
                null);
    }

    // --- Meals ---

    @Transactional(readOnly = true)
    public LibraryApi.MealsResponse meals(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new LibraryApi.MealsResponse(
                meals.listed(userId).stream().map(m -> view(userId, m)).toList());
    }

    @Transactional
    public MealTemplateView createMeal(UUID userId, MealTemplateInput input) {
        rowLevelSecurity.bindUser(userId);
        check(userId, input.items());
        MealTemplate meal = meals.saveAndFlush(new MealTemplate(
                UUID.randomUUID(), userId, input.name(), json.writeValueAsString(input.items()), input.mealSlot()));
        return view(userId, meal);
    }

    @Transactional
    public MealTemplateView updateMeal(UUID userId, UUID id, MealTemplateInput input) {
        rowLevelSecurity.bindUser(userId);
        check(userId, input.items());
        MealTemplate meal = meal(userId, id);
        Problems.requireVersion(meal.getVersion(), input.expectedVersion());
        meal.set(input.name(), json.writeValueAsString(input.items()), input.mealSlot());
        meals.flush();
        return view(userId, meal);
    }

    @Transactional
    public void archiveMeal(UUID userId, UUID id, @Nullable Long expectedVersion) {
        rowLevelSecurity.bindUser(userId);
        MealTemplate meal = meal(userId, id);
        Problems.requireVersion(meal.getVersion(), expectedVersion);
        meal.setArchivedAt(clock.instant());
    }

    /** Logs a whole meal template as one change, with no AI call. */
    @Transactional
    public EntriesApi.ChangeResult logMeal(
            UUID userId, UUID id, LibraryApi.LogMealRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        LocalDate day = request.occurredOn() == null ? entries.currentDay(userId) : request.occurredOn();
        MealTemplate meal = meal(userId, id);
        List<EntryInput> inputs = mealEntries(userId, meal, day, request.time(), request.mealSlot());
        meal.used(clock.instant());
        return entries.logBound(
                userId,
                inputs,
                ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey).withDescription("Logged " + meal.getName()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<EntryInput> mealEntriesBound(UUID userId, UUID mealId, LocalDate day, LocalTime time, MealSlot slot) {
        MealTemplate meal = meal(userId, mealId);
        meal.used(clock.instant());
        return mealEntries(userId, meal, day, time, slot);
    }

    private List<EntryInput> mealEntries(UUID userId, MealTemplate meal, LocalDate day, LocalTime time, MealSlot slot) {
        MealSlot mealSlot = slot != null ? slot : meal.getMealSlot();
        List<EntryInput> inputs = new ArrayList<>();
        for (MealItem item : items(meal)) {
            if (item.foodItemId() != null) {
                inputs.add(foodEntry(userId, item.foodItemId(), item.quantity(), item.unit(), day, time, mealSlot));
            } else {
                inputs.add(new EntryInput(
                        EntryKind.FOOD,
                        day,
                        time,
                        item.description(),
                        Provenance.ESTIMATED,
                        new BigDecimal("0.80"),
                        List.of(),
                        new EntriesApi.FoodFields(
                                mealSlot,
                                item.quantity(),
                                item.unit(),
                                item.kcal(),
                                item.proteinG(),
                                item.carbsG(),
                                item.fatG(),
                                item.sugarG(),
                                item.fibreG(),
                                item.alcoholStd(),
                                null),
                        null,
                        null));
            }
        }
        return inputs;
    }

    // --- Activities ---

    @Transactional(readOnly = true)
    public LibraryApi.ActivitiesResponse activities(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return new LibraryApi.ActivitiesResponse(
                activities.listed(userId).stream().map(this::view).toList());
    }

    @Transactional
    public ActivityItemView createActivity(UUID userId, ActivityItemInput input) {
        rowLevelSecurity.bindUser(userId);
        return saveActivityBound(userId, input, LearnedFrom.EDITED);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ActivityItemView saveActivityBound(UUID userId, ActivityItemInput input, LearnedFrom from) {
        return view(activities.saveAndFlush(new ActivityItem(UUID.randomUUID(), userId, input, from)));
    }

    @Transactional
    public ActivityItemView updateActivity(UUID userId, UUID id, ActivityItemInput input) {
        rowLevelSecurity.bindUser(userId);
        ActivityItem item = activity(userId, id);
        Problems.requireVersion(item.getVersion(), input.expectedVersion());
        item.edited(input);
        activities.flush();
        return view(item);
    }

    @Transactional
    public void archiveActivity(UUID userId, UUID id, @Nullable Long expectedVersion) {
        rowLevelSecurity.bindUser(userId);
        ActivityItem item = activity(userId, id);
        Problems.requireVersion(item.getVersion(), expectedVersion);
        item.setArchivedAt(clock.instant());
    }

    @Transactional
    public EntriesApi.ChangeResult logActivity(
            UUID userId, UUID id, LibraryApi.LogActivityRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        LocalDate day = request.occurredOn() == null ? entries.currentDay(userId) : request.occurredOn();
        EntryInput input = activityEntry(userId, id, request.durationMin(), day, request.time());
        return entries.logBound(userId, List.of(input), ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey));
    }

    /** An entry for a library activity, its burn scaled by duration for per-hour activities. */
    @Transactional(propagation = Propagation.MANDATORY)
    public EntryInput activityEntry(UUID userId, UUID id, BigDecimal durationMin, LocalDate day, LocalTime time) {
        ActivityItem item = activity(userId, id);
        BigDecimal duration = durationMin != null ? durationMin : item.getTypicalDurationMin();
        BigDecimal kcal;
        if (item.getBasis() == ActivityBasis.PER_HOUR) {
            if (duration == null) {
                throw Problems.badRequest("Say how long, for " + item.getName() + ".");
            }
            kcal = item.getTypicalActiveKcal()
                    .multiply(duration)
                    .divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
        } else {
            kcal = item.getTypicalActiveKcal();
        }
        item.used(clock.instant());
        return new EntryInput(
                EntryKind.ACTIVITY,
                day,
                time,
                item.getName(),
                Provenance.ESTIMATED,
                item.getLearnedFrom() == LearnedFrom.DEVICE ? new BigDecimal("0.85") : new BigDecimal("0.75"),
                List.of("Typical burn from your activity library"),
                null,
                new EntriesApi.ActivityFields(item.getType(), duration, null, null, kcal, item.getId()),
                null);
    }

    /**
     * Learns an activity's typical burn from one more observation (FR-ACT-04): from watch data
     * where it exists (a synced watch session, or a gym session the watch recorded), otherwise from
     * estimates the person confirmed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void observeActivity(
            UUID userId, UUID id, BigDecimal activeKcal, BigDecimal durationMin, boolean fromDevice) {
        if (activeKcal == null) {
            return;
        }
        activities.findByIdAndUserId(id, userId).ifPresent(item -> item.observe(activeKcal, durationMin, fromDevice));
    }

    /**
     * {@link #observeActivity} for the library activity that an activity done elsewhere matches: by
     * name or alias, or else the only one of its type. A watch session or a finished gym session
     * calls it, so the library learns from the watch (FR-ACT-04).
     *
     * @return whether an activity matched
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean observeMatching(
            UUID userId, String name, String type, BigDecimal activeKcal, BigDecimal durationMin, boolean fromDevice) {
        if (activeKcal == null) {
            return false;
        }
        List<ActivityItem> all = activities.listed(userId);
        String wanted = name == null ? "" : Library.normalise(name);
        Optional<ActivityItem> match = all.stream()
                .filter(item -> Library.normalise(item.getName()).equals(wanted)
                        || item.getAliases().stream()
                                .anyMatch(a -> Library.normalise(a).equals(wanted)))
                .findFirst();
        if (match.isEmpty() && type != null) {
            List<ActivityItem> ofType =
                    all.stream().filter(item -> type.equals(item.getType())).toList();
            if (ofType.size() == 1) {
                match = Optional.of(ofType.getFirst());
            }
        }
        match.ifPresent(item -> item.observe(activeKcal, durationMin, fromDevice));
        return match.isPresent();
    }

    // --- Chips and suggestions ---

    /** The one-tap chips, most used first; meals for the given slot come first (FR-FOOD-05). */
    @Transactional(readOnly = true)
    public LibraryApi.ChipsResponse chips(UUID userId, MealSlot slot) {
        rowLevelSecurity.bindUser(userId);
        List<MealTemplateView> mealViews = meals.listed(userId).stream()
                .sorted(Comparator.comparing((MealTemplate m) -> slot != null && slot == m.getMealSlot() ? 0 : 1))
                .limit(12)
                .map(m -> view(userId, m))
                .toList();
        return new LibraryApi.ChipsResponse(
                foods.listed(userId).stream().limit(20).map(this::view).toList(),
                mealViews,
                activities.listed(userId).stream().limit(12).map(this::view).toList(),
                measurementChips(userId));
    }

    /** Measurements logged often enough lately to earn a chip, most often first. */
    private List<LibraryApi.MeasurementChip> measurementChips(UUID userId) {
        LocalDate today = entries.currentDay(userId);
        return entries
                .regularMeasurementsBound(userId, today.minusDays(MEASURE_CHIP_DAYS - 1), today, MEASURE_CHIP_AFTER)
                .stream()
                .limit(6)
                .map(regular -> {
                    EntriesApi.MeasurementView m = regular.latest().measurement();
                    return new LibraryApi.MeasurementChip(m.typeKey(), m.label(), m.unit(), m.value(), regular.times());
                })
                .toList();
    }

    /**
     * Foods logged at least three times in the last 60 days that aren't in the library, and foods
     * logged together on several days that aren't a meal template, offered for saving (FR-FOOD-05).
     * Only entries the user logged count: imported totals and backfilled estimates are not foods.
     */
    @Transactional
    public LibraryApi.SuggestionsResponse suggestions(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        LocalDate today = entries.currentDay(userId);
        List<EntriesApi.Entry> food =
                entries
                        .entriesBound(userId, today.minusDays(SUGGEST_DAYS), today, Set.of(EntryKind.FOOD), false)
                        .stream()
                        .filter(e -> e.source().isLoggedByUser())
                        .toList();
        Set<String> known = new HashSet<>();
        foods.listed(userId).forEach(f -> {
            known.add(Library.normalise(f.getName()));
            f.getAliases().forEach(a -> known.add(Library.normalise(a)));
        });
        Map<String, List<EntriesApi.Entry>> byName = new LinkedHashMap<>();
        food.stream()
                .filter(e -> e.food().foodItemId() == null)
                .forEach(e -> byName.computeIfAbsent(
                                Library.normalise(Library.foodName(
                                        e.description(),
                                        e.food().quantity(),
                                        e.food().unit())),
                                k -> new ArrayList<>())
                        .add(e));
        List<LibraryApi.FoodSuggestion> foodSuggestions = byName.entrySet().stream()
                .filter(e -> e.getValue().size() >= SUGGEST_AFTER && !known.contains(e.getKey()))
                .sorted(Comparator.comparing((Map.Entry<String, List<EntriesApi.Entry>> e) ->
                        -e.getValue().size()))
                .limit(10)
                .map(e -> {
                    EntriesApi.Entry latest = e.getValue().getLast();
                    FoodItemInput saved = latest.food().kcal() == null ? null : perBasis(latest);
                    return new LibraryApi.FoodSuggestion(
                            saved == null
                                    ? Library.foodName(
                                            latest.description(),
                                            latest.food().quantity(),
                                            latest.food().unit())
                                    : saved.name(),
                            e.getValue().size(),
                            asInput(latest),
                            saved);
                })
                .toList();

        Set<Set<String>> templates = meals.listed(userId).stream()
                .map(m -> items(m).stream()
                        .map(i -> Library.normalise(i.description()))
                        .collect(Collectors.toSet()))
                .collect(Collectors.toSet());
        Map<Set<String>, Integer> together = new HashMap<>();
        Map<Set<String>, MealSlot> slots = new HashMap<>();
        food.stream()
                .collect(Collectors.groupingBy(
                        e -> e.occurredOn() + "|" + e.food().mealSlot()))
                .values()
                .forEach(group -> {
                    Set<String> names = group.stream()
                            .map(e -> Library.normalise(e.description()))
                            .collect(Collectors.toCollection(TreeSet::new));
                    if (names.size() >= 2) {
                        together.merge(names, 1, Integer::sum);
                        slots.put(names, group.getFirst().food().mealSlot());
                    }
                });
        List<LibraryApi.MealSuggestion> mealSuggestions = together.entrySet().stream()
                .filter(e -> e.getValue() >= SUGGEST_AFTER && !templates.contains(e.getKey()))
                .sorted(Comparator.comparing((Map.Entry<Set<String>, Integer> e) -> -e.getValue()))
                .limit(5)
                .map(e -> new LibraryApi.MealSuggestion(List.copyOf(e.getKey()), e.getValue(), slots.get(e.getKey())))
                .toList();
        return new LibraryApi.SuggestionsResponse(foodSuggestions, mealSuggestions);
    }

    // --- Search, for Claude's tools ---

    /** Library foods whose name or an alias contains any word of the query. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<FoodItemView> searchFoods(UUID userId, String query) {
        Set<String> words = words(query);
        return foods.listed(userId).stream()
                .filter(f -> matches(words, f.getName(), f.getAliases()))
                .limit(10)
                .map(this::view)
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<MealTemplateView> searchMeals(UUID userId, String query) {
        Set<String> words = words(query);
        return meals.listed(userId).stream()
                .filter(m -> matches(words, m.getName(), List.of()))
                .limit(5)
                .map(m -> view(userId, m))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<ActivityItemView> searchActivities(UUID userId, String query) {
        Set<String> words = words(query);
        return activities.listed(userId).stream()
                .filter(a -> matches(words, a.getName(), a.getAliases()) || words.contains(a.getType()))
                .limit(10)
                .map(this::view)
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, Object> export(UUID userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(
                "foods",
                foods.findByUserIdOrderByCreatedAtAsc(userId).stream()
                        .map(this::view)
                        .toList());
        out.put(
                "meals",
                meals.findByUserIdOrderByCreatedAtAsc(userId).stream()
                        .map(m -> view(userId, m))
                        .toList());
        out.put(
                "activities",
                activities.findByUserIdOrderByCreatedAtAsc(userId).stream()
                        .map(this::view)
                        .toList());
        return out;
    }

    // --- Internals ---

    private static Set<String> words(String query) {
        return Set.of(Library.normalise(query == null ? "" : query).split(" ")).stream()
                .filter(w -> w.length() >= 2)
                .collect(Collectors.toSet());
    }

    private static boolean matches(Set<String> words, String name, List<String> aliases) {
        if (words.isEmpty()) {
            return true;
        }
        String haystack = (Library.normalise(name) + " " + String.join(" ", aliases)).toLowerCase(Locale.ROOT);
        return words.stream().anyMatch(haystack::contains);
    }

    private void check(UUID userId, List<MealItem> items) {
        for (MealItem item : items) {
            if (item.foodItemId() == null) {
                if (item.kcal() == null) {
                    throw Problems.badRequest("A meal item that isn't a library food needs its kcal.");
                }
            } else {
                FoodItem food = food(userId, item.foodItemId());
                Library.factor(food.getBasis(), item.quantity(), item.unit());
            }
        }
    }

    private List<MealItem> items(MealTemplate meal) {
        return json.readValue(meal.getItems(), new TypeReference<List<MealItem>>() {});
    }

    private static String describe(FoodItem item, BigDecimal quantity, String unit) {
        if (quantity == null) {
            return item.getName();
        }
        String u = unitOrDefault(item.getBasis(), unit);
        return switch (item.getBasis()) {
            case PER_100G, PER_100ML -> item.getName() + ", " + Library.plain(quantity) + " " + u;
            case PER_PIECE, PER_SERVING ->
                quantity.compareTo(BigDecimal.ONE) == 0
                        ? item.getName()
                        : Library.plain(quantity) + " × " + item.getName();
        };
    }

    private static String unitOrDefault(FoodBasis basis, String unit) {
        if (unit != null && !unit.isBlank()) {
            return unit.strip();
        }
        return servingUnit(basis);
    }

    private static String servingUnit(FoodBasis basis) {
        return switch (basis) {
            case PER_100G -> "g";
            case PER_100ML -> "ml";
            case PER_PIECE -> "piece";
            case PER_SERVING -> "serving";
        };
    }

    private static EntryInput asInput(EntriesApi.Entry e) {
        return new EntryInput(
                EntryKind.FOOD,
                null,
                null,
                e.description(),
                e.provenance(),
                e.confidence(),
                e.assumptions(),
                e.food(),
                null,
                null);
    }

    private FoodItem food(UUID userId, UUID id) {
        return foods.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such library food"));
    }

    private MealTemplate meal(UUID userId, UUID id) {
        return meals.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such meal"));
    }

    private ActivityItem activity(UUID userId, UUID id) {
        return activities
                .findByIdAndUserId(id, userId)
                .orElseThrow(() -> Problems.notFound("No such library activity"));
    }

    FoodItemView view(FoodItem f) {
        return new FoodItemView(
                f.getId(),
                f.getName(),
                List.copyOf(f.getAliases()),
                f.getBasis(),
                f.getServingNote(),
                Library.plain(f.getServeSize()),
                Library.plain(f.getKcal()),
                Library.plain(f.getProteinG()),
                Library.plain(f.getCarbsG()),
                Library.plain(f.getFatG()),
                Library.plain(f.getSugarG()),
                Library.plain(f.getFibreG()),
                Library.plain(f.getAlcoholStd()),
                f.getProvenance(),
                f.getUseCount(),
                f.getLastUsedAt(),
                f.getVersion());
    }

    private MealTemplateView view(UUID userId, MealTemplate m) {
        List<MealItem> items = items(m);
        BigDecimal kcal = BigDecimal.ZERO;
        for (MealItem item : items) {
            if (item.foodItemId() != null) {
                FoodItem food =
                        foods.findByIdAndUserId(item.foodItemId(), userId).orElse(null);
                if (food != null) {
                    kcal = kcal.add(Library.times(
                            food.getKcal(), Library.factor(food.getBasis(), item.quantity(), item.unit()), 1));
                }
            } else if (item.kcal() != null) {
                kcal = kcal.add(item.kcal());
            }
        }
        return new MealTemplateView(
                m.getId(),
                m.getName(),
                m.getMealSlot(),
                items,
                Library.plain(kcal),
                m.getUseCount(),
                m.getLastUsedAt(),
                m.getVersion());
    }

    ActivityItemView view(ActivityItem a) {
        return new ActivityItemView(
                a.getId(),
                a.getName(),
                List.copyOf(a.getAliases()),
                a.getType(),
                a.getBasis(),
                Library.plain(a.getTypicalActiveKcal()),
                Library.plain(a.getTypicalDurationMin()),
                a.getLearnedFrom(),
                a.getSamples(),
                a.getUseCount(),
                a.getLastUsedAt(),
                a.getVersion());
    }
}
