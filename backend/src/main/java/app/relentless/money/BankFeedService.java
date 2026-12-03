package app.relentless.money;

import app.relentless.common.web.Problems;
import app.relentless.money.BankFeedApi.BankFeedAccountView;
import app.relentless.money.BankFeedApi.BankFeedConnectView;
import app.relentless.money.BankFeedApi.BankFeedView;
import app.relentless.money.BankFeedApi.BankFeedsResponse;
import app.relentless.money.BankFeedProvider.FeedAccount;
import app.relentless.money.BankFeedProvider.FeedBalance;
import app.relentless.money.BankFeedProvider.FeedRecord;
import app.relentless.money.BankFeedProvider.Page;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bank feeds (FR-MON-17): connecting through a provider's consent, fetching records and balances into
 * money accounts, and disconnecting. Records from a feed follow the same rules as any source (§4.21):
 * each keeps its id at the provider, nothing is fetched twice, a record already loaded from a bank file
 * isn't doubled, a pending record is replaced when it posts, and an account's covered-to date moves only
 * as far as the feed is complete. Nothing is inferred, and nothing from a feed is logged.
 *
 * <p>Fetching happens when the person opens Money or pulls to refresh, while they're there, so a Private
 * account is always unlocked when it runs (FR-KEY-07).
 *
 * <p>INTEGRATION(money-feeds): a background fetch every {@code money.feedRefreshHours} hours needs a
 * scheduler (SPEC §8.6, Cloud Scheduler), which is the owner's to set up; a consent within 14 days of its
 * end goes on To check; connected people are counted for usage (FR-ADM-05).
 */
@Service
public class BankFeedService {

    /** How soon before a consent ends it shows as ending (FR-MON-17). */
    static final int EXPIRING_DAYS = 14;

    private static final Logger log = LoggerFactory.getLogger(BankFeedService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BankFeedProperties properties;
    private final Map<String, BankFeedProvider> providers = new HashMap<>();
    private final MoneyService money;
    private final MoneyStarters starters;
    private final BankFeedConnectionRepository connections;
    private final BankFeedAccountRepository feedAccounts;
    private final MoneyAccountRepository accounts;
    private final MoneyTransactionRepository transactions;
    private final MoneyBalanceRepository balances;
    private final MoneyCategoriserFactory categoriser;
    private final Clock clock;

    BankFeedService(
            BankFeedProperties properties,
            List<BankFeedProvider> providers,
            MoneyService money,
            MoneyStarters starters,
            BankFeedConnectionRepository connections,
            BankFeedAccountRepository feedAccounts,
            MoneyAccountRepository accounts,
            MoneyTransactionRepository transactions,
            MoneyBalanceRepository balances,
            MoneyCategoriserFactory categoriser,
            Clock clock) {
        this.properties = properties;
        for (BankFeedProvider p : providers) {
            this.providers.put(p.key(), p);
        }
        this.money = money;
        this.starters = starters;
        this.connections = connections;
        this.feedAccounts = feedAccounts;
        this.accounts = accounts;
        this.transactions = transactions;
        this.balances = balances;
        this.categoriser = categoriser;
        this.clock = clock;
    }

    /** Whether the person can connect a feed, and the feeds they have. */
    @Transactional(readOnly = true)
    public BankFeedsResponse feeds(UUID userId) {
        money.on(userId);
        return response(userId);
    }

    /** Starts connecting: a pending connection, and the provider's consent page to send the person to. */
    @Transactional
    public BankFeedConnectView connect(UUID userId) {
        money.on(userId);
        BankFeedProvider provider = provider(userId);
        UUID id = UUID.randomUUID();
        byte[] nonce = new byte[18];
        RANDOM.nextBytes(nonce);
        String state = id + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);
        connections.save(new BankFeedConnection(id, userId, provider.key(), state));
        return new BankFeedConnectView(id, provider.consentUrl(state, properties.returnUrl()));
    }

    /**
     * Finishes connecting once the provider sends the person back: each shared account becomes a money
     * account, or joins one of theirs with the same last four digits so file imports and the feed don't
     * double up (FR-MON-06), and the first fetch runs.
     */
    @Transactional
    public BankFeedsResponse complete(UUID userId, String state, String code) {
        money.on(userId);
        BankFeedConnection c = pending(userId, state);
        BankFeedProvider provider = provider(userId);
        BankFeedProvider.Consent consent;
        try {
            consent = provider.complete(code);
        } catch (RuntimeException e) {
            c.fail();
            connections.save(c);
            throw e;
        }
        c.consented(consent.userRef(), consent.expiresOn());
        connections.save(c);
        Set<UUID> fed = new HashSet<>();
        for (BankFeedAccount f : feedAccounts.findByUserId(userId)) {
            fed.add(f.getAccountId());
        }
        for (FeedAccount shared : provider.accounts(consent.userRef())) {
            MoneyAccount account = join(userId, shared, fed);
            fed.add(account.getId());
            feedAccounts.save(new BankFeedAccount(UUID.randomUUID(), userId, c.getId(), shared.ref(), account.getId()));
        }
        fetch(userId, c, provider);
        return response(userId);
    }

    /**
     * Fetches every active feed now. With {@code ifDue}, only feeds not fetched in the last few minutes,
     * for opening Money; pulling to refresh fetches regardless.
     */
    @Transactional
    public BankFeedsResponse sync(UUID userId, boolean ifDue) {
        money.on(userId);
        if (!properties.allows(userId)) {
            return response(userId);
        }
        Instant now = clock.instant();
        for (BankFeedConnection c : connections.findByUserIdOrderByCreatedAt(userId)) {
            if (c.getStatus() != BankFeedConnection.Status.ACTIVE) {
                continue;
            }
            Instant last = c.getLastSyncedAt();
            if (ifDue
                    && last != null
                    && last.plus(Duration.ofMinutes(properties.minutesBetweenFetches()))
                            .isAfter(now)) {
                continue;
            }
            BankFeedProvider provider = providers.get(c.getProvider());
            if (provider == null) {
                continue;
            }
            fetch(userId, c, provider);
        }
        return response(userId);
    }

    /**
     * Disconnects a feed: the consent is withdrawn with the provider, nothing more arrives, and what
     * arrived is kept or, if the person asks, deleted (FR-MON-17).
     */
    @Transactional
    public BankFeedsResponse disconnect(UUID userId, UUID id, boolean keepRecords) {
        money.on(userId);
        BankFeedConnection c = connections
                .findByIdAndUserId(id, userId)
                .orElseThrow(() -> Problems.notFound("There's no such bank feed."));
        String ref = c.getProviderUserRef();
        BankFeedProvider provider = providers.get(c.getProvider());
        if (c.getStatus() == BankFeedConnection.Status.ACTIVE && ref != null && provider != null) {
            provider.disconnect(ref);
        }
        c.end();
        connections.save(c);
        Instant now = clock.instant();
        for (BankFeedAccount f : feedAccounts.findByConnectionId(c.getId())) {
            if (!keepRecords) {
                for (MoneyTransaction t :
                        transactions.findByUserIdAndAccountIdAndDeletedAtIsNull(userId, f.getAccountId())) {
                    if (t.getSource() == MoneyTransaction.Source.FEED) {
                        t.delete(now);
                    }
                }
            }
            feedAccounts.delete(f);
        }
        log.info("Bank feed {} disconnected, records {}", c.getId(), keepRecords ? "kept" : "deleted");
        return response(userId);
    }

    // --- Fetching ---

    private void fetch(UUID userId, BankFeedConnection c, BankFeedProvider provider) {
        LocalDate today = money.today(userId);
        LocalDate ends = c.getConsentExpiresOn();
        String ref = c.getProviderUserRef();
        if (ref == null) {
            return;
        }
        if (ends != null && today.isAfter(ends)) {
            c.end();
            connections.save(c);
            return;
        }
        MoneyCategoriser places = categoriser.forUser(userId);
        Map<String, UUID> byRef = new HashMap<>();
        int added = 0;
        for (BankFeedAccount f : feedAccounts.findByConnectionId(c.getId())) {
            MoneyAccount account = money.account(userId, f.getAccountId());
            if (account.getArchivedAt() != null) {
                continue;
            }
            byRef.put(f.getProviderAccountRef(), account.getId());
            Page page = provider.records(ref, f.getProviderAccountRef(), f.getCursor(), today);
            added += write(userId, account, page, places, today);
            f.setCursor(page.cursor());
            feedAccounts.save(f);
        }
        for (FeedBalance b : provider.balances(ref, today)) {
            UUID accountId = byRef.get(b.accountRef());
            if (accountId == null || b.on().isAfter(today)) {
                continue;
            }
            balances.deleteAll(balances.findByUserIdAndAccountIdAndOnDateAndSource(
                    userId, accountId, b.on(), MoneyBalance.Source.FEED));
            balances.save(new MoneyBalance(
                    UUID.randomUUID(), userId, accountId, b.on(), b.cents(), MoneyBalance.Source.FEED));
        }
        c.synced(clock.instant());
        connections.save(c);
        log.info("Bank feed {} fetched: {} new records", c.getId(), added);
    }

    /** Writes one account's fetch, and returns how many records were new. */
    private int write(UUID userId, MoneyAccount account, Page page, MoneyCategoriser places, LocalDate today) {
        UUID accountId = account.getId();
        Instant now = clock.instant();
        Set<String> pendingNow = new HashSet<>();
        for (FeedRecord r : page.pending()) {
            pendingNow.add(r.id());
        }
        Set<String> known = new HashSet<>();
        Map<String, Integer> loaded = new HashMap<>();
        for (MoneyTransaction t : transactions.findByUserIdAndAccountIdAndDeletedAtIsNull(userId, accountId)) {
            if (t.getSource() == MoneyTransaction.Source.FEED) {
                String id = t.getSourceId();
                // A pending record that's no longer pending has posted, or was dropped by the bank.
                if (t.isPending() && (id == null || !pendingNow.contains(id))) {
                    t.delete(now);
                    continue;
                }
                if (id != null) {
                    known.add(id);
                }
            } else if (!t.isPending()) {
                loaded.merge(key(t.getOccurredOn(), t.getAmountCents(), t.getDescriptionClean()), 1, Integer::sum);
            }
        }
        int added = 0;
        for (FeedRecord r : page.posted()) {
            if (known.contains(r.id()) || r.on().isAfter(today)) {
                continue;
            }
            String clean = MoneyDescriptions.clean(r.description());
            // Already loaded from a bank file or typed: the feed doesn't double it up (FR-MON-06).
            String k = key(r.on(), r.cents(), clean);
            if (loaded.containsKey(k)) {
                loaded.computeIfPresent(k, (x, n) -> n > 1 ? n - 1 : null);
                known.add(r.id());
                continue;
            }
            save(userId, accountId, r, clean, false, places);
            known.add(r.id());
            added++;
        }
        for (FeedRecord r : page.pending()) {
            if (known.contains(r.id()) || r.on().isAfter(today)) {
                continue;
            }
            save(userId, accountId, r, MoneyDescriptions.clean(r.description()), true, places);
            known.add(r.id());
            added++;
        }
        LocalDate to = page.completeTo();
        if (to != null && !account.isKeptByHand()) {
            if (to.isAfter(today)) {
                to = today;
            }
            LocalDate covered = account.getCoveredTo();
            LocalDate from = page.completeFrom();
            boolean gap = covered != null && from != null && from.isAfter(covered.plusDays(1));
            if (!gap && (covered == null || to.isAfter(covered))) {
                account.coveredTo(to);
                accounts.save(account);
            }
        }
        return added;
    }

    private void save(
            UUID userId,
            UUID accountId,
            FeedRecord r,
            @Nullable String clean,
            boolean pending,
            MoneyCategoriser places) {
        MoneyTransaction t = new MoneyTransaction(UUID.randomUUID(), userId, MoneyTransaction.Source.FEED);
        t.set(accountId, r.on(), r.cents(), MoneyDescriptions.mask(r.description()), clean, null, pending);
        t.setSourceRef(r.id(), null);
        MoneyCategoriser.Placed placed = places.place(accountId, r.cents(), clean);
        if (placed != null) {
            t.categorise(placed.categoryId(), placed.confirmed());
        }
        transactions.save(t);
    }

    private static String key(LocalDate on, long cents, @Nullable String description) {
        return on + "|" + cents + "|" + (description == null ? "" : description.toLowerCase(Locale.ROOT));
    }

    // --- Helpers ---

    /** The money account a shared account feeds: one of theirs with the same last four digits, or a new one. */
    private MoneyAccount join(UUID userId, FeedAccount shared, Set<UUID> fed) {
        String last4 = shared.last4();
        if (last4 != null) {
            for (MoneyAccount a : accounts.findByUserIdOrderByCreatedAt(userId)) {
                if (a.getArchivedAt() == null && !fed.contains(a.getId()) && last4.equals(a.getLast4())) {
                    return a;
                }
            }
        }
        String kindKey = shared.kind();
        MoneyStarters.AccountKind kind =
                (kindKey == null ? null : starters.kind(kindKey).orElse(null));
        if (kind == null) {
            kind = starters.kinds().getFirst();
        }
        MoneyAccount a =
                new MoneyAccount(UUID.randomUUID(), userId, shared.name(), kind.key(), kind.savings(), kind.byHand());
        a.setLast4(last4);
        return accounts.save(a);
    }

    private BankFeedConnection pending(UUID userId, String state) {
        int dot = state.indexOf('.');
        UUID id;
        try {
            id = UUID.fromString(dot < 0 ? state : state.substring(0, dot));
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest("That consent isn't one this app started.");
        }
        BankFeedConnection c = connections
                .findByIdAndUserId(id, userId)
                .filter(x -> x.getStatus() == BankFeedConnection.Status.PENDING)
                .filter(x -> Objects.equals(x.getState(), state))
                .orElseThrow(() -> Problems.badRequest("That consent isn't one this app started."));
        return c;
    }

    private BankFeedProvider provider(UUID userId) {
        BankFeedProvider provider = providers.get(properties.providerKey());
        if (!properties.allows(userId) || provider == null) {
            throw Problems.notFound("Bank feeds aren't available yet.");
        }
        return provider;
    }

    private BankFeedsResponse response(UUID userId) {
        LocalDate today = money.today(userId);
        Map<UUID, List<BankFeedAccountView>> byConnection = new HashMap<>();
        for (BankFeedAccount f : feedAccounts.findByUserId(userId)) {
            accounts.findByIdAndUserId(f.getAccountId(), userId)
                    .ifPresent(a -> byConnection
                            .computeIfAbsent(f.getConnectionId(), k -> new ArrayList<>())
                            .add(new BankFeedAccountView(a.getId(), a.getName())));
        }
        List<BankFeedView> feeds = new ArrayList<>();
        for (BankFeedConnection c : connections.findByUserIdOrderByCreatedAt(userId)) {
            if (c.getStatus() == BankFeedConnection.Status.PENDING) {
                continue;
            }
            feeds.add(new BankFeedView(
                    c.getId(),
                    status(c, today),
                    c.getConsentExpiresOn(),
                    c.getLastSyncedAt(),
                    byConnection.getOrDefault(c.getId(), List.of())));
        }
        boolean available = properties.allows(userId) && providers.containsKey(properties.providerKey());
        return new BankFeedsResponse(available, feeds);
    }

    private static String status(BankFeedConnection c, LocalDate today) {
        LocalDate ends = c.getConsentExpiresOn();
        if (c.getStatus() == BankFeedConnection.Status.ACTIVE
                && ends != null
                && !ends.isAfter(today.plusDays(EXPIRING_DAYS))) {
            return "EXPIRING";
        }
        return c.getStatus().name();
    }
}
