package app.relentless.money;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A bank feed provider (FR-MON-17): an accredited CDR provider that runs the consent and gives an API,
 * behind one interface so a second provider, or moving between them, changes no screen and no rule. The
 * adapter in use is chosen by configuration ({@code relentless.money.feeds.provider}).
 */
interface BankFeedProvider {

    /** The adapter's key, stored on each connection: lowercase letters, digits and underscores. */
    String key();

    /**
     * Where to send the person to consent: the provider's pages, where they pick their bank, sign in at
     * the bank's own page and choose accounts. The provider sends them back to {@code returnTo} with
     * {@code state} and a code.
     */
    String consentUrl(String state, String returnTo);

    /** Turns the code the provider sent back into a consent. */
    Consent complete(String code);

    /** The accounts the person shared. */
    List<FeedAccount> accounts(String userRef);

    /**
     * Posted records after {@code cursor} (all the provider holds when null), and the records still
     * pending. A pending record has its own id and is replaced by the posted one when it posts.
     */
    Page records(String userRef, String accountRef, @Nullable String cursor, LocalDate today);

    /** Each shared account's balance now. */
    List<FeedBalance> balances(String userRef, LocalDate today);

    /** Withdraws the consent with the provider. */
    void disconnect(String userRef);

    /** A consent: the provider's reference for the person, and the last day it lasts to. */
    record Consent(String userRef, @Nullable LocalDate expiresOn) {}

    /**
     * An account shared through the feed. The kind is a key in {@code money/account-kinds.yml}, or
     * null when the provider can't say.
     */
    record FeedAccount(
            String ref,
            String name,
            @Nullable String kind,
            @Nullable String last4) {}

    /** A record: its id at the provider, its day, signed cents (money out is negative) and description. */
    record FeedRecord(
            String id, LocalDate on, long cents, @Nullable String description) {}

    /**
     * What a fetch returned: posted records, the cursor to fetch from next time, the days the posted
     * records are complete for (null when the provider can't say), and the records still pending.
     */
    record Page(
            List<FeedRecord> posted,
            @Nullable String cursor,
            @Nullable LocalDate completeFrom,
            @Nullable LocalDate completeTo,
            List<FeedRecord> pending) {}

    record FeedBalance(String accountRef, long cents, LocalDate on) {}
}
