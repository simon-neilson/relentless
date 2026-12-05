package app.relentless.demo;

import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoProperties;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentProperties;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sessions.SessionRegistryService;
import jakarta.persistence.EntityManager;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The demo profiles (SPEC FR-ACC-12): shared accounts of made-up people that anyone can open from
 * the sign-in screen, each keeping what people change in it.
 *
 * <p>A profile has a live account, which people sign in to, and a baseline account, the copy that
 * Reset puts back. A built-in profile is built from its persona file the first time someone opens
 * it. Its persona's simulated watch, phone and scale go on feeding the live account through the day,
 * as a real one's would: opening it fills in what they'd have sent since, and one left for days is
 * first copied forward, moving its sessions to the copy, so its goals and Today never go stale.
 *
 * <p>Copies are made row by row in the database ({@code demo_copy_account}), which works because
 * demo accounts share one data key.
 */
@Service
public class DemoService implements DisposableBean {

    /**
     * How long a demo account's simulated sources count as up to date. Filling one in reads its
     * recent history back from the database (about a megabyte), so it's done at most this often
     * while it's in use, rather than on every request.
     */
    public static final Duration FRESH_FOR = Duration.ofMinutes(30);

    private static final Logger log = LoggerFactory.getLogger(DemoService.class);

    private final JdbcTemplate jdbc;
    private final Personas personas;
    private final DemoSeeder seeder;
    private final DemoProperties properties;
    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final ConsentProperties consents;
    private final SessionRegistryService registries;
    private final Clock clock;
    private final TransactionTemplate transactions;

    /** Builds or fills in demos one at a time, behind the people using them (see catchUpLater). */
    private final ExecutorService background =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    private final Set<UUID> building = ConcurrentHashMap.newKeySet();

    DemoService(
            JdbcTemplate jdbc,
            Personas personas,
            DemoSeeder seeder,
            DemoProperties properties,
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            ConsentProperties consents,
            SessionRegistryService registries,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.consents = consents;
        this.registries = registries;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.jdbc = jdbc;
        this.personas = personas;
        this.seeder = seeder;
        this.properties = properties;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /**
     * A demo profile.
     *
     * @param persona the persona file it's built from; null for a copy made with Save as
     * @param feed the persona whose simulated sources feed it; null for none
     * @param live its live account and how far its data runs; null until it's first opened
     * @param baseline the copy Reset puts back; null until it's first built
     */
    public record DemoProfile(
            UUID id,
            @Nullable String persona,
            String name,
            String summary,
            int position,
            @Nullable String feed,
            @Nullable Account live,
            @Nullable Account baseline,
            @Nullable String timezone,
            Instant createdAt) {}

    /**
     * A demo account and how far its data runs.
     *
     * @param fedUntil the moment its made-up data runs to
     * @param origin the day its persona's trends end on, moved forward with it
     */
    public record Account(UUID userId, Instant fedUntil, LocalDate origin) {}

    public boolean enabled() {
        return properties.enabled();
    }

    /**
     * Lists every persona file as a built-in profile when the server starts, so the chooser offers
     * it before anyone has built it. A built-in profile an admin deleted stays deleted.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void addPersonasOnStart() {
        if (!enabled()) {
            return;
        }
        addMissingPersonas();
        if (properties.prebuild()) {
            // People before the managers who look after them, so a manager built ahead shares
            // with every one of them at once.
            List<DemoProfile> unbuilt = profiles().stream()
                    .filter(p -> p.live() == null)
                    .sorted(Comparator.comparing(p -> isManager(p) ? 1 : 0))
                    .toList();
            unbuilt.forEach(p -> catchUpLater(p.id(), properties.prebuildZone()));
        }
    }

    private boolean isManager(DemoProfile profile) {
        return personas.get(profile.persona()).map(Persona::manager).isPresent();
    }

    /**
     * The profiles to choose from, in order. Built-in ones are listed before they're first built.
     * Only reads: the persona files are added when the server starts.
     */
    @Transactional(readOnly = true)
    public List<DemoProfile> profiles() {
        if (!enabled()) {
            return List.of();
        }
        return jdbc.query(
                "select * from app.demo_profile where deleted_at is null order by position, created_at",
                DemoService::row);
    }

    /**
     * The live account of a profile, to sign in to, brought up to now: built if it has never been
     * opened, and otherwise filled in with what its sources would have sent since it was last
     * opened. The caller's transaction holds the profile until it commits, so two people opening it
     * at once don't both build it.
     *
     * @param timezone the timezone to build it in, the first time it's opened
     */
    @Transactional
    public UUID liveAccount(UUID profileId, String timezone) {
        requireEnabled();
        DemoProfile profile = lock(profileId);
        String zone = profile.timezone() != null ? profile.timezone() : timezone;
        UUID live;
        if (profile.live() == null) {
            Account baseline = baseline(profile, zone);
            Account now = current(baseline, profile.feed(), zone, false);
            saveAccounts(profileId, now, baseline, zone);
            live = now.userId();
        } else {
            live = keepCurrent(profile).userId();
        }
        linkManagers(profile, live, zone);
        return live;
    }

    /**
     * Brings a live demo account up to now when its session is renewed, and says which account the
     * session now belongs to: a demo left for days is moved forward to a new account, and its
     * sessions with it. Any other account is left alone.
     */
    @Transactional
    public UUID keepCurrent(UUID liveUserId) {
        if (!enabled()) {
            return liveUserId;
        }
        return jdbc
                .query(
                        "select * from app.demo_profile where live_user_id = ? and deleted_at is null for update",
                        DemoService::row,
                        liveUserId)
                .stream()
                .findFirst()
                .map(profile -> {
                    UUID live = keepCurrent(profile).userId();
                    linkManagers(profile, live, profile.timezone() == null ? "UTC" : profile.timezone());
                    return live;
                })
                .orElse(liveUserId);
    }

    /**
     * Keeps a demo manager's People in step with the demo accounts sharing with them (FR-SHR-13),
     * after {@code profile}'s live account was opened or moved forward. A demo manager opened gets
     * the role and a share from each of its people, whose profiles are built if they never were.
     * One of those people moved forward to a new account shares again with the manager's live
     * account, if it has one: a share ends with the account it came from.
     */
    private void linkManagers(DemoProfile profile, UUID live, String zone) {
        Optional<Persona> persona = personas.get(profile.persona());
        if (persona.isPresent() && persona.get().manager() != null) {
            Persona.Manager manager = persona.get().manager();
            jdbc.queryForObject(
                    "select app.demo_link_manager(?, ?, ?, ?)::text",
                    String.class,
                    live,
                    persona.get().profile().preferredName(),
                    manager.title(),
                    consents.currentVersion(ConsentKind.MANAGER_TERMS));
            for (Persona.Sharer sharer : manager.peopleOrEmpty()) {
                builtIn(sharer.persona()).ifPresent(p -> {
                    // The manager doesn't wait for their people: one already built shares at once
                    // and is filled in behind them; one never built shares once it's built.
                    Account person = p.live();
                    if (person != null) {
                        share(person.userId(), live, sharer);
                    }
                    // Filling one in reads its recent history back from the database, so one
                    // filled in lately is left as it is.
                    if (person == null || !fresh(person)) {
                        catchUpLater(p.id(), zone);
                    }
                });
            }
            rowLevelSecurity.bindUser(live);
            return;
        }
        if (profile.persona() == null) {
            return;
        }
        for (Persona p : personas.all()) {
            if (p.manager() == null) {
                continue;
            }
            for (Persona.Sharer sharer : p.manager().peopleOrEmpty()) {
                if (sharer.persona().equals(profile.persona())) {
                    builtIn(p.key()).map(DemoProfile::live).ifPresent(manager -> share(live, manager.userId(), sharer));
                    rowLevelSecurity.bindUser(live);
                }
            }
        }
    }

    /**
     * Opens a profile as {@link #liveAccount} would, after this transaction commits, in the
     * background and one at a time: built if it never was, otherwise filled in to now. Building one
     * takes a minute or more, and a manager shouldn't wait for their people, nor anyone for a demo
     * built ahead when the server starts. A person built here shares with their manager as opening
     * them would, so they join the manager's People as each one is ready. Someone opening the same
     * profile meanwhile waits on its lock for this to finish rather than starting again.
     */
    private void catchUpLater(UUID profileId, String zone) {
        Runnable build = () -> {
            if (!building.add(profileId)) {
                return;
            }
            background.submit(KeyUnlock.carry(() -> {
                try {
                    transactions.executeWithoutResult(status -> liveAccount(profileId, zone));
                } catch (RuntimeException e) {
                    log.warn("Couldn't build demo profile {}", profileId, e);
                } finally {
                    building.remove(profileId);
                }
            }));
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    build.run();
                }
            });
        } else {
            build.run();
        }
    }

    @Override
    public void destroy() {
        background.shutdownNow();
    }

    /**
     * Shares {@code person}'s areas with {@code manager}, after copying the person's starter
     * categories as opening the app would, so each has an id to share. Leaves the transaction bound
     * to the person.
     */
    private void share(UUID person, UUID manager, Persona.Sharer sharer) {
        rowLevelSecurity.bindUser(person);
        registries.seed(person);
        entityManager.flush();
        jdbc.queryForObject(
                "select app.demo_share(?, ?, ?, ?, ?)",
                UUID.class,
                person,
                manager,
                sharer.categories() == null
                        ? new String[0]
                        : sharer.categories().toArray(String[]::new),
                sharer.body(),
                consents.currentVersion(ConsentKind.SHARE));
    }

    /** The built-in profile made from a persona, unless an admin deleted it. */
    private Optional<DemoProfile> builtIn(String persona) {
        return jdbc
                .query(
                        "select * from app.demo_profile where persona = ? and deleted_at is null",
                        DemoService::row,
                        persona)
                .stream()
                .findFirst();
    }

    /**
     * Fills in a live demo account's sources up to now, while someone is using it, if no one else is
     * already doing so. It never moves the account: a demo left for days is moved when its session
     * is next renewed.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void topUp(UUID liveUserId) {
        if (!enabled()) {
            return;
        }
        jdbc
                .query(
                        "select * from app.demo_profile where live_user_id = ? and deleted_at is null"
                                + " for update skip locked",
                        DemoService::row,
                        liveUserId)
                .stream()
                .findFirst()
                .ifPresent(profile -> {
                    if (!topUp(profile)) {
                        // Filled in lately, and its people with it.
                        return;
                    }
                    // A demo manager looks at their people's days: theirs are filled in too, so
                    // People shows what they did up to now, and anyone not yet built is (FR-SHR-13).
                    boolean manager = personas.get(profile.persona())
                            .map(Persona::manager)
                            .isPresent();
                    DemoProfile now = lock(profile.id());
                    Account live = now.live();
                    String zone = now.timezone();
                    if (manager && live != null && zone != null) {
                        linkManagers(now, live.userId(), zone);
                    }
                });
    }

    /**
     * Fills in a profile's live account up to now, unless it was filled in lately or it's days behind
     * and has to be moved. Says whether it did.
     */
    private boolean topUp(DemoProfile profile) {
        Account live = profile.live();
        String zone = profile.timezone();
        if (live != null && zone != null && !fresh(live) && daysBehind(live, ZoneId.of(zone)) < 2) {
            keepCurrent(profile);
            return true;
        }
        return false;
    }

    /**
     * Saves a profile, as it is now with everything people changed, as a new profile with its own
     * live account and baseline (an admin's Save as). Its sources go on feeding it as they fed the
     * profile it came from.
     */
    @Transactional
    public DemoProfile saveAs(UUID adminId, UUID profileId, String name, String summary) {
        requireEnabled();
        audited(adminId, profileId);
        Integer count =
                jdbc.queryForObject("select count(*) from app.demo_profile where deleted_at is null", Integer.class);
        if (count != null && count >= properties.maxProfiles()) {
            throw Problems.conflict("There are already " + count + " demo profiles. Delete one first.");
        }
        DemoProfile source = lock(profileId);
        String zone = source.timezone() == null ? "UTC" : source.timezone();
        liveAccount(profileId, zone);
        Account from = Objects.requireNonNull(lock(profileId).live());
        Account baseline = new Account(copy(from.userId(), 0), from.fedUntil(), from.origin());
        Account live = new Account(copy(from.userId(), 0), from.fedUntil(), from.origin());
        UUID id = UUID.randomUUID();
        Integer position =
                jdbc.queryForObject("select coalesce(max(position), 0) + 1 from app.demo_profile", Integer.class);
        jdbc.update(
                "insert into app.demo_profile (id, persona, name, summary, position, feed, timezone)"
                        + " values (?, null, ?, ?, ?, ?, ?)",
                id,
                name.strip(),
                summary == null ? "" : summary.strip(),
                position,
                source.feed(),
                zone);
        saveAccounts(id, live, baseline, zone);
        log.info("Saved demo profile {} as {}", profileId, id);
        return lock(id);
    }

    /**
     * Puts a profile back as it was saved: a built-in one is built again from its persona file, a
     * copy goes back to how it was when it was saved, then its sources fill in the time since.
     * People signed in to it stay signed in.
     */
    @Transactional
    public DemoProfile reset(UUID adminId, UUID profileId) {
        requireEnabled();
        audited(adminId, profileId);
        DemoProfile profile = lock(profileId);
        String zone = profile.timezone() == null ? "UTC" : profile.timezone();
        Account baseline;
        if (profile.persona() != null) {
            Account old = profile.baseline();
            if (old != null) {
                deleteAccount(old.userId());
            }
            baseline = build(profile, zone);
        } else {
            Account saved = profile.baseline();
            if (saved == null) {
                throw Problems.conflict("This demo profile has nothing saved to reset it to.");
            }
            baseline = saved;
        }
        Account live = current(baseline, profile.feed(), zone, false);
        Account previous = profile.live();
        if (previous != null) {
            moveSessions(previous.userId(), live.userId());
            deleteAccount(previous.userId());
        }
        saveAccounts(profileId, live, baseline, zone);
        log.info("Reset demo profile {}", profileId);
        return lock(profileId);
    }

    /**
     * Deletes a profile and its accounts, signing out everyone in it. A built-in profile stays gone,
     * rather than being built again.
     */
    @Transactional
    public void delete(UUID adminId, UUID profileId) {
        requireEnabled();
        audited(adminId, profileId);
        DemoProfile profile = lock(profileId);
        Account live = profile.live();
        if (live != null) {
            deleteAccount(live.userId());
        }
        Account baseline = profile.baseline();
        if (baseline != null) {
            deleteAccount(baseline.userId());
        }
        if (profile.persona() != null) {
            jdbc.update(
                    "update app.demo_profile set deleted_at = now(), live_user_id = null, baseline_user_id = null,"
                            + " updated_at = now() where id = ?",
                    profileId);
        } else {
            jdbc.update("delete from app.demo_profile where id = ?", profileId);
        }
        log.info("Deleted demo profile {}", profileId);
    }

    /** Renames a profile, or changes its line in the chooser. */
    @Transactional
    public DemoProfile describe(UUID adminId, UUID profileId, String name, String summary) {
        requireEnabled();
        audited(adminId, profileId);
        lock(profileId);
        jdbc.update(
                "update app.demo_profile set name = ?, summary = ?, updated_at = now() where id = ?",
                name.strip(),
                summary == null ? "" : summary.strip(),
                profileId);
        return lock(profileId);
    }

    /** The profile's baseline, built from its persona the first time. */
    private Account baseline(DemoProfile profile, String zone) {
        if (profile.baseline() != null) {
            return profile.baseline();
        }
        return build(profile, zone);
    }

    private Account build(DemoProfile profile, String zone) {
        Persona persona = personas.get(profile.persona())
                .orElseThrow(() -> Problems.conflict("This demo profile's made-up person is no longer there."));
        DemoSeeder.Built built = seeder.build(persona, zone);
        entityManager.flush();
        entityManager.clear();
        log.info("Built demo persona {} from {} days of history", persona.key(), persona.historyDays());
        return new Account(built.userId(), built.fedUntil(), built.origin());
    }

    /** Brings the profile's live account up to now and records how far it runs. */
    private Account keepCurrent(DemoProfile profile) {
        Account live = Objects.requireNonNull(profile.live());
        String zone = profile.timezone() == null ? "UTC" : profile.timezone();
        Account now = current(live, profile.feed(), zone, true);
        if (!now.userId().equals(live.userId())) {
            moveSessions(live.userId(), now.userId());
            deleteAccount(live.userId());
            log.info("Moved demo profile {} forward to today", profile.id());
        }
        jdbc.update(
                "update app.demo_profile set live_user_id = ?, live_fed_until = ?, live_origin = ?,"
                        + " updated_at = now() where id = ?",
                now.userId(),
                Timestamp.from(now.fedUntil()),
                Date.valueOf(now.origin()),
                profile.id());
        return now;
    }

    /**
     * An account brought up to now. One whose data stops before yesterday is first copied forward
     * so its last day is yesterday (a copy is always made when {@code inPlace} is false); then its
     * sources fill in the rest, to this moment.
     */
    private Account current(Account account, @Nullable String feedKey, String zone, boolean inPlace) {
        ZoneId zoneId = ZoneId.of(zone);
        Optional<Persona> feed = feedKey == null ? Optional.empty() : personas.get(feedKey);
        long behind = daysBehind(account, zoneId);
        int shift = (int) (feed.isPresent() ? Math.max(0, behind - 1) : behind);
        Account moved = account;
        if (shift > 0 || !inPlace) {
            moved = new Account(
                    copy(account.userId(), shift),
                    account.fedUntil().plus(shift, ChronoUnit.DAYS),
                    account.origin().plusDays(shift));
        }
        if (feed.isEmpty()) {
            return moved;
        }
        Instant now = clock.instant();
        entityManager.clear();
        seeder.feed(moved.userId(), feed.get(), zoneId, moved.origin(), moved.fedUntil(), now);
        entityManager.flush();
        entityManager.clear();
        return new Account(moved.userId(), now.isAfter(moved.fedUntil()) ? now : moved.fedUntil(), moved.origin());
    }

    /** Whether an account was filled in within {@link #FRESH_FOR}, so filling it in again can wait. */
    private boolean fresh(Account account) {
        return account.fedUntil().isAfter(clock.instant().minus(FRESH_FOR));
    }

    private long daysBehind(Account account, ZoneId zone) {
        LocalDate fed = LocalDate.ofInstant(account.fedUntil(), zone);
        return Math.max(0, ChronoUnit.DAYS.between(fed, LocalDate.now(clock.withZone(zone))));
    }

    private void saveAccounts(UUID profileId, Account live, Account baseline, String zone) {
        jdbc.update(
                "update app.demo_profile set live_user_id = ?, live_fed_until = ?, live_origin = ?,"
                        + " baseline_user_id = ?, baseline_fed_until = ?, baseline_origin = ?, timezone = ?,"
                        + " updated_at = now() where id = ?",
                live.userId(),
                Timestamp.from(live.fedUntil()),
                Date.valueOf(live.origin()),
                baseline.userId(),
                Timestamp.from(baseline.fedUntil()),
                Date.valueOf(baseline.origin()),
                zone,
                profileId);
    }

    private UUID copy(UUID from, int shiftDays) {
        entityManager.flush();
        return jdbc.queryForObject("select app.demo_copy_account(?, ?)", UUID.class, from, shiftDays);
    }

    private void moveSessions(UUID from, UUID to) {
        jdbc.queryForObject("select app.demo_move_sessions(?, ?)::text", String.class, from, to);
    }

    private void deleteAccount(UUID userId) {
        entityManager.flush();
        entityManager.clear();
        jdbc.queryForObject("select app.demo_delete_account(?)", Boolean.class, userId);
    }

    private void addMissingPersonas() {
        for (Persona p : personas.all()) {
            jdbc.update(
                    "insert into app.demo_profile (id, persona, name, summary, position, feed)"
                            + " values (?, ?, ?, ?, ?, ?) on conflict (persona) where persona is not null do update set name = excluded.name,"
                            + " summary = excluded.summary, position = excluded.position",
                    UUID.randomUUID(),
                    p.key(),
                    p.name(),
                    p.summary() == null ? "" : p.summary(),
                    p.position(),
                    p.key());
        }
    }

    private DemoProfile lock(UUID profileId) {
        addMissingPersonas();
        Optional<DemoProfile> profile = jdbc
                .query(
                        "select * from app.demo_profile where id = ? and deleted_at is null for update",
                        DemoService::row,
                        profileId)
                .stream()
                .findFirst();
        return profile.orElseThrow(() -> Problems.notFound("There's no such demo profile."));
    }

    /** Records which admin changed which profile (FR-ADM-14), before anything else is written. */
    private void audited(UUID adminId, UUID profileId) {
        rowLevelSecurity.bindUser(adminId);
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_CHANGED_DEMO, "demo_profile", profileId);
        entityManager.flush();
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw Problems.of(HttpStatus.NOT_FOUND, "There are no demo accounts here.");
        }
    }

    private static DemoProfile row(ResultSet rs, int n) throws SQLException {
        return new DemoProfile(
                rs.getObject("id", UUID.class),
                rs.getString("persona"),
                rs.getString("name"),
                rs.getString("summary"),
                rs.getInt("position"),
                rs.getString("feed"),
                account(rs, "live"),
                account(rs, "baseline"),
                rs.getString("timezone"),
                rs.getTimestamp("created_at").toInstant());
    }

    private static @Nullable Account account(ResultSet rs, String which) throws SQLException {
        UUID userId = rs.getObject(which + "_user_id", UUID.class);
        Timestamp fedUntil = rs.getTimestamp(which + "_fed_until");
        Date origin = rs.getDate(which + "_origin");
        if (userId == null || fedUntil == null || origin == null) {
            return null;
        }
        return new Account(userId, fedUntil.toInstant(), origin.toLocalDate());
    }
}
