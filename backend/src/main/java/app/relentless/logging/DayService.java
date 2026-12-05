package app.relentless.logging;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.logging.EntriesApi.DayTotals;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Days and their status (SPEC §3, §5.1). A day is open while it's being logged and closes when the
 * user says so or, on its own, at the cut-off hour the next day. Only explicit closes and re-opens
 * are stored, so reading a day never writes.
 */
@Service
public class DayService {

    private static final EntryService.DayLog NOTHING_LOGGED = new EntryService.DayLog(false, false);

    private final DayRepository days;
    private final EntryService entries;
    private final RowLevelSecurity rowLevelSecurity;
    private final AppUserRepository users;
    private final SettingsService settings;
    private final Clock clock;

    DayService(
            DayRepository days,
            EntryService entries,
            RowLevelSecurity rowLevelSecurity,
            AppUserRepository users,
            SettingsService settings,
            Clock clock) {
        this.days = days;
        this.entries = entries;
        this.rowLevelSecurity = rowLevelSecurity;
        this.users = users;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional
    public EntriesApi.DayView get(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return view(userId, date);
    }

    /** "Done for today" (SPEC §5.1). */
    @Transactional
    public EntriesApi.DayView close(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        Day day = days.findByUserIdAndDate(userId, date).orElseGet(() -> new Day(UUID.randomUUID(), userId, date));
        if (!day.isClosed()) {
            day.close(clock.instant());
        }
        days.saveAndFlush(day);
        return view(userId, date);
    }

    /** Opens a day again, even one that closed on its own; it then stays open until closed. */
    @Transactional
    public EntriesApi.DayView reopen(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        Day day = days.findByUserIdAndDate(userId, date).orElseGet(() -> new Day(UUID.randomUUID(), userId, date));
        day.reopen();
        days.saveAndFlush(day);
        return view(userId, date);
    }

    /** A summary of each day in a range, for the day picker and gap prompts (FR-BACK-02, FR-BACK-07). */
    @Transactional
    public EntriesApi.DaysResponse range(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        if (to.isBefore(from) || from.plusDays(366).isBefore(to)) {
            throw Problems.badRequest("A range runs forwards, for at most a year.");
        }
        Map<LocalDate, List<Entry>> byDay = entries.entriesBound(userId, from, to, null, false).stream()
                .collect(Collectors.groupingBy(Entry::occurredOn));
        Map<LocalDate, Day> stored = storedDays(userId, from, to);
        Settings s = settings(userId);
        List<EntriesApi.DaySummary> summaries = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            List<Entry> dayEntries = byDay.getOrDefault(d, List.of());
            Status status = status(d, Optional.ofNullable(stored.get(d)), dayEntries, s);
            summaries.add(new EntriesApi.DaySummary(
                    d, status.status(), totals(dayEntries).kcal(), dayEntries.size()));
        }
        return new EntriesApi.DaysResponse(summaries);
    }

    /**
     * Unlogged days in the recent past, newest first, for the "tell me roughly what happened"
     * prompt (FR-BACK-07). How far back it looks is {@code gaps.promptWindowDays}; today isn't
     * included. Only days after the user started using the app count (see {@link
     * EntryService#firstUseDay}): nobody is asked about the time before they'd logged anything.
     */
    @Transactional
    public EntriesApi.GapsResponse gaps(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        int window = settings.value(userId, "gaps.promptWindowDays").asInt();
        LocalDate today = entries.currentDay(userId);
        Optional<LocalDate> firstUse = entries.firstUseDayBound(userId);
        if (window <= 0 || firstUse.isEmpty()) {
            return new EntriesApi.GapsResponse(List.of(), window);
        }
        LocalDate from = today.minusDays(window);
        if (!firstUse.get().isBefore(from)) {
            from = firstUse.get().plusDays(1);
        }
        LocalDate to = today.minusDays(1);
        if (from.isAfter(to)) {
            return new EntriesApi.GapsResponse(List.of(), window);
        }
        Map<LocalDate, DayStatus> statuses = statuses(userId, from, to);
        List<LocalDate> gaps = statuses.entrySet().stream()
                .filter(e -> e.getValue() == DayStatus.UNLOGGED)
                .map(Map.Entry::getKey)
                .sorted(java.util.Comparator.reverseOrder())
                .toList();
        return new EntriesApi.GapsResponse(gaps, window);
    }

    /**
     * Each day's status in a range, for the engine: only closed and reconstructed days count as
     * complete (SPEC §5.1). For callers in a transaction bound to the user.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<LocalDate, DayStatus> statuses(UUID userId, LocalDate from, LocalDate to) {
        // Only food and activity decide a day's status, and only by counts, so the database sends
        // those rather than every entry: the engine asks for months at a time, on most screens.
        Map<LocalDate, EntryService.DayLog> logs = entries.dayLogsBound(userId, from, to);
        Map<LocalDate, Day> stored = storedDays(userId, from, to);
        Settings s = settings(userId);
        Map<LocalDate, DayStatus> result = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            EntryService.DayLog log = logs.getOrDefault(d, NOTHING_LOGGED);
            result.put(
                    d,
                    status(d, Optional.ofNullable(stored.get(d)), log.logged(), log.reconstructedOnly(), s)
                            .status());
        }
        return result;
    }

    /**
     * The days in a range the person closed themselves ("done for today") and haven't reopened. Only
     * on these does a day with no food logged count as a day nothing was eaten; a day that closed on
     * its own at the cut-off says nothing about intake (SPEC §5.1). For callers in a transaction
     * bound to the user.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<LocalDate> closedByHand(UUID userId, LocalDate from, LocalDate to) {
        return days.findByUserIdAndDateBetween(userId, from, to).stream()
                .filter(Day::isClosed)
                .map(Day::getDate)
                .collect(Collectors.toSet());
    }

    private EntriesApi.DayView view(UUID userId, LocalDate date) {
        List<Entry> dayEntries = entries.entriesBound(userId, date, date, null, false);
        Status status = status(date, days.findByUserIdAndDate(userId, date), dayEntries, settings(userId));
        return new EntriesApi.DayView(
                date, status.status(), status.closedAt(), status.autoClosed(), totals(dayEntries), dayEntries);
    }

    private record Settings(ZoneId zone, int cutoffHour, Instant now) {}

    private record Status(DayStatus status, Instant closedAt, boolean autoClosed) {}

    private Settings settings(UUID userId) {
        return new Settings(
                ZoneId.of(users.findById(userId).orElseThrow().getTimezone()),
                settings.value(userId, "day.cutoffHour").asInt(),
                clock.instant());
    }

    private static Status status(LocalDate date, Optional<Day> stored, List<Entry> dayEntries, Settings s) {
        boolean logged = dayEntries.stream().anyMatch(e -> e.kind() != EntryKind.MEASUREMENT);
        List<Entry> food =
                dayEntries.stream().filter(e -> e.kind() == EntryKind.FOOD).toList();
        boolean reconstructed =
                !food.isEmpty() && food.stream().allMatch(e -> e.provenance() == Provenance.RECONSTRUCTED);
        return status(date, stored, logged, reconstructed, s);
    }

    /**
     * A day's status from whether anything was logged and whether all its food was reconstructed.
     */
    private static Status status(
            LocalDate date, Optional<Day> stored, boolean logged, boolean reconstructed, Settings s) {
        Instant autoClose = DayClock.autoCloseAt(date, s.zone(), s.cutoffHour());
        Instant closedAt;
        boolean auto = false;
        if (stored.isPresent()) {
            closedAt = stored.get().isClosed() ? stored.get().getClosedAt() : null;
        } else if (logged && !s.now().isBefore(autoClose)) {
            closedAt = autoClose;
            auto = true;
        } else {
            closedAt = null;
        }
        if (closedAt == null) {
            return new Status(logged ? DayStatus.OPEN : DayStatus.UNLOGGED, null, false);
        }
        return new Status(reconstructed ? DayStatus.RECONSTRUCTED : DayStatus.CLOSED, closedAt, auto);
    }

    private Map<LocalDate, Day> storedDays(UUID userId, LocalDate from, LocalDate to) {
        return days.findByUserIdAndDateBetween(userId, from, to).stream()
                .collect(Collectors.toMap(Day::getDate, Function.identity()));
    }

    static DayTotals totals(List<Entry> dayEntries) {
        BigDecimal kcal = BigDecimal.ZERO;
        BigDecimal protein = BigDecimal.ZERO;
        BigDecimal carbs = BigDecimal.ZERO;
        BigDecimal fat = BigDecimal.ZERO;
        BigDecimal sugar = BigDecimal.ZERO;
        BigDecimal fibre = BigDecimal.ZERO;
        BigDecimal alcohol = BigDecimal.ZERO;
        BigDecimal active = BigDecimal.ZERO;
        int steps = 0;
        int foodCount = 0;
        int activityCount = 0;
        int measurementCount = 0;
        for (Entry e : dayEntries) {
            switch (e.kind()) {
                case FOOD -> {
                    foodCount++;
                    kcal = Numbers.sum(kcal, e.food().kcal());
                    protein = Numbers.sum(protein, e.food().proteinG());
                    carbs = Numbers.sum(carbs, e.food().carbsG());
                    fat = Numbers.sum(fat, e.food().fatG());
                    sugar = Numbers.sum(sugar, e.food().sugarG());
                    fibre = Numbers.sum(fibre, e.food().fibreG());
                    alcohol = Numbers.sum(alcohol, e.food().alcoholStd());
                }
                case ACTIVITY -> {
                    activityCount++;
                    active = Numbers.sum(active, e.activity().activeKcal());
                    steps += e.activity().steps() == null ? 0 : e.activity().steps();
                }
                case MEASUREMENT -> measurementCount++;
            }
        }
        return new DayTotals(
                Numbers.plain(kcal),
                Numbers.plain(protein),
                Numbers.plain(carbs),
                Numbers.plain(fat),
                Numbers.plain(sugar),
                Numbers.plain(fibre),
                Numbers.plain(alcohol),
                Numbers.plain(active),
                steps,
                foodCount,
                activityCount,
                measurementCount);
    }
}
