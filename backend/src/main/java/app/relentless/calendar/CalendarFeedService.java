package app.relentless.calendar;

import app.relentless.calendar.CalendarFeedsApi.AddCalendarFeedRequest;
import app.relentless.calendar.CalendarFeedsApi.CalendarFeedView;
import app.relentless.calendar.CalendarFeedsApi.CalendarFeedsResponse;
import app.relentless.calendar.CalendarFeedsApi.ComingUpItemView;
import app.relentless.calendar.CalendarFeedsApi.ComingUpResponse;
import app.relentless.calendar.CalendarFeedsApi.UpdateCalendarFeedRequest;
import app.relentless.calendar.CalendarHttp.Failure;
import app.relentless.calendar.CalendarHttp.ReadException;
import app.relentless.calendar.ComingUpFilter.Choices;
import app.relentless.calendar.ICalendar.Event;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoUsers;
import app.relentless.common.web.Problems;
import app.relentless.settings.UserDay;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Calendar feeds and Coming up (FR-SRC-08). A feed is read when it's added, and again when the person
 * opens the app and its last read is old: never in the background, so it works the same for a Private
 * account (FR-KEY-07). A calendar is read outside any transaction, and what it brought is saved after.
 * Nothing here makes a session, a plan or a goal (FR-TRN-45).
 */
@Service
public class CalendarFeedService {

    private static final Logger log = LoggerFactory.getLogger(CalendarFeedService.class);

    private final CalendarFeedRepository feeds;
    private final ComingUpItemRepository items;
    private final CalendarHttp http;
    private final CalendarFeedProperties properties;
    private final AppUserRepository users;
    private final DemoUsers demoUsers;
    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final UserDay days;
    private final Clock clock;

    CalendarFeedService(
            CalendarFeedRepository feeds,
            ComingUpItemRepository items,
            CalendarHttp http,
            CalendarFeedProperties properties,
            AppUserRepository users,
            DemoUsers demoUsers,
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            UserDay days,
            Clock clock) {
        this.feeds = feeds;
        this.items = items;
        this.http = http;
        this.properties = properties;
        this.users = users;
        this.demoUsers = demoUsers;
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.days = days;
        this.clock = clock;
    }

    /** Your calendar feeds. */
    public CalendarFeedsResponse list(UUID userId) {
        return inTransaction(userId, () -> {
            Map<UUID, Long> counts = items.findByUserIdOrderByStartsOn(userId).stream()
                    .collect(Collectors.groupingBy(ComingUpItem::getFeedId, Collectors.counting()));
            return new CalendarFeedsResponse(
                    feeds.findByUserIdOrderByCreatedAt(userId).stream()
                            .map(f -> view(f, counts.getOrDefault(f.getId(), 0L).intValue()))
                            .toList(),
                    properties.maxFeeds());
        });
    }

    /** Reads a calendar, and saves it only once it reads (FR-SRC-08). */
    public CalendarFeedsResponse add(UUID userId, AddCalendarFeedRequest request) {
        if (demoUsers.isDemo(userId)) {
            // A demo takes in nothing real (FR-ACC-12).
            throw Problems.of(HttpStatus.FORBIDDEN, "A demo account can't subscribe to a calendar.");
        }
        URI uri = checked(request.link());
        Choices choices = new Choices(
                !Boolean.FALSE.equals(request.leaveOutRepeats()),
                clean(request.onlyWords()),
                clean(request.leaveOutWords()));
        ZoneId zone = zone(userId);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        List<Event> kept;
        try {
            kept = ComingUpFilter.keep(parse(http.read(uri), zone), today, end(today), choices);
        } catch (ReadException e) {
            throw unreadable(e.failure());
        }
        run(userId, () -> {
            if (feeds.findByUserIdOrderByCreatedAt(userId).size() >= properties.maxFeeds()) {
                throw Problems.conflict("You have " + properties.maxFeeds() + " calendars, the most there can be.");
            }
            checkCategory(userId, request.categoryId());
            CalendarFeed feed =
                    new CalendarFeed(UUID.randomUUID(), userId, request.name().strip(), uri.toString(), uri.getHost());
            feed.setCategoryId(request.categoryId());
            feed.setLeaveOutRepeats(choices.leaveOutRepeats());
            feed.setOnlyWords(joined(choices.onlyWords()));
            feed.setLeaveOutWords(joined(choices.leaveOutWords()));
            feed.read(clock.instant());
            feeds.saveAndFlush(feed);
            save(userId, feed, kept);
        });
        return list(userId);
    }

    /** Changes a calendar's name and choices, and reads it again with them. */
    public CalendarFeedsResponse update(UUID userId, UUID feedId, UpdateCalendarFeedRequest request) {
        run(userId, () -> {
            CalendarFeed feed = feed(userId, feedId);
            checkCategory(userId, request.categoryId());
            feed.setName(request.name().strip());
            feed.setCategoryId(request.categoryId());
            feed.setLeaveOutRepeats(request.leaveOutRepeats());
            feed.setOnlyWords(joined(clean(request.onlyWords())));
            feed.setLeaveOutWords(joined(clean(request.leaveOutWords())));
        });
        refresh(userId, Set.of(feedId));
        return list(userId);
    }

    /** Reads a calendar now. */
    public CalendarFeedsResponse readNow(UUID userId, UUID feedId) {
        run(userId, () -> feed(userId, feedId));
        refresh(userId, Set.of(feedId));
        return list(userId);
    }

    /** Removes a calendar, its link and everything it brought in (FR-SRC-08). */
    public CalendarFeedsResponse remove(UUID userId, UUID feedId) {
        run(userId, () -> {
            CalendarFeed feed = feed(userId, feedId);
            items.deleteAll(items.findByFeedId(feedId));
            feeds.delete(feed);
        });
        return list(userId);
    }

    /**
     * What's coming up from today, reading first any feed whose last read is older than
     * {@code readAfter}.
     *
     * @param days how many days, today included
     */
    public ComingUpResponse comingUp(UUID userId, int days) {
        Instant stale = clock.instant().minus(properties.readAfter());
        Set<UUID> due = inTransaction(
                userId,
                () -> feeds.findByUserIdOrderByCreatedAt(userId).stream()
                        .filter(f -> isStale(f.getLastReadAt(), stale))
                        .map(CalendarFeed::getId)
                        .collect(Collectors.toSet()));
        if (!due.isEmpty()) {
            try {
                refresh(userId, due);
            } catch (DataIntegrityViolationException e) {
                // Another request read the same calendar at the same moment and saved it first.
                log.info("Calendar feed read twice at once; the other read was kept");
            }
        }
        LocalDate today = today(userId);
        return inTransaction(userId, () -> {
            List<CalendarFeed> mine = feeds.findByUserIdOrderByCreatedAt(userId);
            Map<UUID, CalendarFeed> byId =
                    mine.stream().collect(Collectors.toMap(CalendarFeed::getId, Function.identity()));
            List<ComingUpItemView> shown = items
                    .findByUserIdAndStartsOnBetweenOrderByStartsOnAscStartsAtAsc(
                            userId, today, today.plusDays(Math.max(1, days) - 1L))
                    .stream()
                    .filter(i -> !i.isHidden() && byId.containsKey(i.getFeedId()))
                    .map(i -> view(i, byId.get(i.getFeedId())))
                    .toList();
            int failing = (int) mine.stream()
                    .filter(f -> f.getStatus() == CalendarFeed.Status.FAILING)
                    .count();
            return new ComingUpResponse(shown, !mine.isEmpty(), failing);
        });
    }

    /** Hides an item, or shows it again. */
    public void hide(UUID userId, UUID itemId, boolean hidden) {
        run(userId, () -> {
            ComingUpItem item =
                    items.findById(itemId).orElseThrow(() -> Problems.notFound("That item isn't coming up."));
            item.setHidden(hidden);
        });
    }

    /**
     * The coach's view: the next {@code coachDays} days' items, not hidden, as lines. Read only from what's
     * saved, so the coach never waits on a calendar.
     */
    public List<String> coachLines(UUID userId, LocalDate today) {
        ZoneId zone = zone(userId);
        return inTransaction(userId, () -> {
            Map<UUID, CalendarFeed> byId = feeds.findByUserIdOrderByCreatedAt(userId).stream()
                    .collect(Collectors.toMap(CalendarFeed::getId, Function.identity()));
            return items
                    .findByUserIdAndStartsOnBetweenOrderByStartsOnAscStartsAtAsc(
                            userId, today, today.plusDays(properties.coachDays() - 1L))
                    .stream()
                    .filter(i -> !i.isHidden() && byId.containsKey(i.getFeedId()))
                    .map(i -> {
                        Instant at = i.getStartsAt();
                        String time = at == null
                                ? ""
                                : " " + at.atZone(zone).toLocalTime().withSecond(0);
                        return i.getStartsOn() + time + ": " + i.getTitle() + " ("
                                + byId.get(i.getFeedId()).getName() + ")";
                    })
                    .toList();
        });
    }

    /** Your feeds and their items, for export. The link never leaves. */
    public List<Map<String, Object>> export(UUID userId) {
        return inTransaction(userId, () -> {
            Map<UUID, List<ComingUpItem>> byFeed = items.findByUserIdOrderByStartsOn(userId).stream()
                    .collect(Collectors.groupingBy(ComingUpItem::getFeedId));
            List<Map<String, Object>> out = new ArrayList<>();
            for (CalendarFeed f : feeds.findByUserIdOrderByCreatedAt(userId)) {
                Map<String, Object> row = new HashMap<>();
                row.put(
                        "feed",
                        view(f, byFeed.getOrDefault(f.getId(), List.of()).size()));
                row.put(
                        "comingUp",
                        byFeed.getOrDefault(f.getId(), List.of()).stream()
                                .map(i -> view(i, f))
                                .toList());
                out.add(row);
            }
            return out;
        });
    }

    private void refresh(UUID userId, Set<UUID> feedIds) {
        record Due(UUID id, String url, Choices choices) {}
        List<Due> due = inTransaction(
                userId,
                () -> feeds.findByUserIdOrderByCreatedAt(userId).stream()
                        .filter(f -> feedIds.contains(f.getId()))
                        .map(f -> new Due(
                                f.getId(),
                                f.getUrl(),
                                new Choices(
                                        f.isLeaveOutRepeats(), lines(f.getOnlyWords()), lines(f.getLeaveOutWords()))))
                        .toList());
        ZoneId zone = zone(userId);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        for (Due d : due) {
            List<Event> kept = null;
            Failure failure = null;
            try {
                kept = ComingUpFilter.keep(parse(http.read(http.check(d.url())), zone), today, end(today), d.choices());
            } catch (ReadException e) {
                failure = e.failure();
            }
            List<Event> read = kept;
            Failure failed = failure;
            run(userId, () -> {
                feeds.findById(d.id()).ifPresent(feed -> {
                    if (failed != null) {
                        feed.failed(clock.instant(), failed.name());
                    } else {
                        feed.read(clock.instant());
                        save(userId, feed, read);
                    }
                });
            });
        }
    }

    /** Saves what a calendar brought: updates what's there, adds what's new, drops what's gone. */
    private void save(UUID userId, CalendarFeed feed, List<Event> kept) {
        Map<String, ComingUpItem> existing = items.findByFeedId(feed.getId()).stream()
                .collect(Collectors.toMap(ComingUpItem::getUidHash, Function.identity(), (a, b) -> a));
        Set<String> seen = new java.util.HashSet<>();
        for (Event e : kept) {
            String hash = hash(e.uid());
            seen.add(hash);
            ComingUpItem item = existing.get(hash);
            if (item == null) {
                item = new ComingUpItem(UUID.randomUUID(), userId, feed.getId(), hash);
                item.update(e.day(), e.at(), title(e.title()));
                items.save(item);
            } else {
                item.update(e.day(), e.at(), title(e.title()));
            }
        }
        existing.values().stream().filter(i -> !seen.contains(i.getUidHash())).forEach(items::delete);
        items.flush();
    }

    private static List<Event> parse(String text, ZoneId zone) {
        try {
            return ICalendar.events(text, zone);
        } catch (ICalendar.NotACalendarException e) {
            throw new ReadException(Failure.NOT_A_CALENDAR);
        }
    }

    private URI checked(String link) {
        try {
            return http.check(link);
        } catch (ReadException e) {
            throw unreadable(e.failure());
        }
    }

    /** What the person sees when a calendar can't be added. */
    static org.springframework.web.ErrorResponseException unreadable(Failure failure) {
        String detail = switch (failure) {
            case BAD_LINK -> "That isn't a calendar link. Paste a link that starts with https:// or webcal://.";
            case PRIVATE_ADDRESS -> "That link points to a private network, which Relentless can't read.";
            case UNREACHABLE -> "That calendar's site couldn't be reached. Check the link and try again.";
            case TIMEOUT -> "That calendar took too long to answer. Try again in a moment.";
            case NOT_FOUND -> "There's no calendar at that link. It may have changed: copy it again.";
            case REFUSED -> "That calendar's site wouldn't share it. Copy the link again from where you got it.";
            case TOO_BIG -> "That calendar is too big to read.";
            case NOT_A_CALENDAR -> "That link isn't a calendar. Look for an iCal or calendar subscription link.";
        };
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }

    private CalendarFeed feed(UUID userId, UUID feedId) {
        return feeds.findById(feedId)
                .filter(f -> f.getUserId().equals(userId))
                .orElseThrow(() -> Problems.notFound("There's no such calendar."));
    }

    private void checkCategory(UUID userId, @Nullable UUID categoryId) {
        if (categoryId == null) {
            return;
        }
        List<?> found = entityManager
                .createNativeQuery("""
                        select id from {h-schema}session_category
                        where user_id = :user and id = :id and archived_at is null
                        """)
                .setParameter("user", userId)
                .setParameter("id", categoryId)
                .getResultList();
        if (found.isEmpty()) {
            throw Problems.badRequest("That isn't one of your categories.");
        }
    }

    private static boolean isStale(@Nullable Instant lastRead, Instant stale) {
        return lastRead == null || lastRead.isBefore(stale);
    }

    private LocalDate end(LocalDate today) {
        return today.plusDays(properties.daysAhead());
    }

    /** Today as the person counts it: just after midnight, it's still yesterday (SPEC §5.1). */
    private LocalDate today(UUID userId) {
        return days.today(userId);
    }

    private ZoneId zone(UUID userId) {
        return inTransaction(
                userId,
                () -> users.findById(userId)
                        .map(AppUser::getTimezone)
                        .map(ZoneId::of)
                        .orElse(ZoneId.of("UTC")));
    }

    private <T> T inTransaction(UUID userId, java.util.function.Supplier<T> work) {
        return java.util.Objects.requireNonNull(transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        }));
    }

    private void run(UUID userId, Runnable work) {
        transactions.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(userId);
            work.run();
        });
    }

    private static String title(String title) {
        return title.length() <= 200 ? title : title.substring(0, 199) + "…";
    }

    private static List<String> clean(@Nullable List<String> words) {
        if (words == null) {
            return List.of();
        }
        return words.stream()
                .map(w -> w.replaceAll("\\s+", " ").strip())
                .filter(w -> !w.isEmpty())
                .distinct()
                .toList();
    }

    private static @Nullable String joined(List<String> words) {
        return words.isEmpty() ? null : String.join("\n", words);
    }

    private static List<String> lines(@Nullable String words) {
        return words == null
                ? List.of()
                : Arrays.stream(words.split("\n")).filter(w -> !w.isBlank()).toList();
    }

    private static String hash(String uid) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(uid.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static CalendarFeedView view(CalendarFeed f, int itemCount) {
        return new CalendarFeedView(
                f.getId(),
                f.getName(),
                f.getHost(),
                f.getCategoryId(),
                f.isLeaveOutRepeats(),
                lines(f.getOnlyWords()),
                lines(f.getLeaveOutWords()),
                f.getStatus().name(),
                f.getLastReadAt(),
                f.getLastError(),
                itemCount);
    }

    private static ComingUpItemView view(ComingUpItem i, CalendarFeed f) {
        return new ComingUpItemView(
                i.getId(),
                f.getId(),
                f.getName(),
                f.getCategoryId(),
                i.getTitle(),
                i.getStartsOn(),
                i.getStartsAt(),
                i.isHidden());
    }
}
