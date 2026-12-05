package app.relentless.money;

import app.relentless.common.web.Problems;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * A made-up bank, in process, for building and testing feeds before a provider is signed up (FR-MON-17,
 * FR-MON-18 step 1). Consent is given at once, two accounts are shared, and each day has a few
 * made-up records, worked out from the person's reference and the day, so the same day always reads the
 * same. The last two days are pending and post two days later. Nothing here is anyone's real money.
 *
 * <p>INTEGRATION(money-feeds): a provider's own adapter (its consent pages, accounts, transactions and
 * balances APIs and its sandbox banks) replaces this once the owner has signed up with one (SPEC §15 Q2).
 */
@Component
class SandboxBankFeedProvider implements BankFeedProvider {

    static final String KEY = "sandbox";
    static final String CODE = "sandbox-consent";

    /** How far back the first fetch reaches. */
    static final int HISTORY_DAYS = 90;

    private static final String EVERYDAY = "everyday";
    private static final String SAVINGS = "savings";
    private static final String[] SHOPS = {
        "EXAMPLE GROCER 0421", "CORNER CAFE", "CITY BUS FARE", "EXAMPLE PHARMACY", "FUEL STOP 17", "BOOK NOOK"
    };

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String consentUrl(String state, String returnTo) {
        String sep = returnTo.contains("?") ? "&" : "?";
        return returnTo + sep + "state=" + URLEncoder.encode(state, StandardCharsets.UTF_8) + "&code=" + CODE;
    }

    @Override
    public Consent complete(String code) {
        if (!CODE.equals(code)) {
            throw Problems.badRequest("The bank didn't give consent.");
        }
        return new Consent("sandbox-" + UUID.randomUUID(), null);
    }

    @Override
    public List<FeedAccount> accounts(String userRef) {
        return List.of(
                new FeedAccount(EVERYDAY, "Sandbox everyday", "everyday", "0101"),
                new FeedAccount(SAVINGS, "Sandbox savings", "savings", "0202"));
    }

    @Override
    public Page records(String userRef, String accountRef, @Nullable String cursor, LocalDate today) {
        LocalDate postedTo = today.minusDays(2);
        LocalDate from = cursor == null
                ? today.minusDays(HISTORY_DAYS)
                : LocalDate.parse(cursor).plusDays(1);
        List<FeedRecord> posted = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(postedTo); d = d.plusDays(1)) {
            posted.addAll(day(userRef, accountRef, d, false));
        }
        List<FeedRecord> pending = new ArrayList<>();
        for (LocalDate d = postedTo.plusDays(1); !d.isAfter(today); d = d.plusDays(1)) {
            pending.addAll(day(userRef, accountRef, d, true));
        }
        String next = from.isAfter(postedTo) ? cursor : postedTo.toString();
        return new Page(posted, next, from, postedTo, pending);
    }

    @Override
    public List<FeedBalance> balances(String userRef, LocalDate today) {
        List<FeedBalance> out = new ArrayList<>();
        for (FeedAccount a : accounts(userRef)) {
            long cents = EVERYDAY.equals(a.ref()) ? 250_000 : 1_000_000;
            for (LocalDate d = today.minusDays(HISTORY_DAYS); !d.isAfter(today); d = d.plusDays(1)) {
                for (FeedRecord r : day(userRef, a.ref(), d, false)) {
                    cents += r.cents();
                }
            }
            out.add(new FeedBalance(a.ref(), cents, today));
        }
        return out;
    }

    @Override
    public void disconnect(String userRef) {
        // The sandbox holds no consent to withdraw.
    }

    /** One day's records for an account, the same every time it's asked. */
    private static List<FeedRecord> day(String userRef, String accountRef, LocalDate on, boolean pending) {
        String prefix = (pending ? "p:" : "") + accountRef + ":" + on + ":";
        List<FeedRecord> out = new ArrayList<>();
        if (SAVINGS.equals(accountRef)) {
            if (on.getDayOfMonth() == 16) {
                out.add(new FeedRecord(prefix + 0, on, 50_000, "TRANSFER FROM EVERYDAY"));
            }
            return out;
        }
        if (on.getDayOfMonth() == 15) {
            out.add(new FeedRecord(prefix + "pay", on, 320_000, "SALARY EXAMPLE CO"));
        }
        if (on.getDayOfMonth() == 16) {
            out.add(new FeedRecord(prefix + "save", on, -50_000, "TRANSFER TO SAVINGS"));
        }
        SplittableRandom random = new SplittableRandom((userRef + "|" + accountRef + "|" + on).hashCode());
        int count = random.nextInt(4);
        for (int n = 0; n < count; n++) {
            String shop = SHOPS[random.nextInt(SHOPS.length)];
            long cents = -(500 + random.nextInt(11_500));
            out.add(new FeedRecord(prefix + n, on, cents, shop));
        }
        return out;
    }
}
