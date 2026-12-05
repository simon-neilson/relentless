package app.relentless.money;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The operator's settings for bank feeds (FR-MON-17, FR-MON-18, SPEC §10 {@code money.feeds},
 * {@code money.feedUsers}, {@code money.feedRefreshHours}).
 *
 * @param enabled on once a provider is signed up (or, on staging, with the sandbox)
 * @param provider the key of the adapter in use
 * @param users the accounts allowed to connect a feed during the trial; empty means everyone with Money on
 * @param refreshMinutes the least time between two fetches of one connection, inside the CDR's limit on calls
 * @param returnTo where the provider sends the person back to after consent
 */
@ConfigurationProperties("relentless.money.feeds")
public record BankFeedProperties(
        boolean enabled,
        @Nullable String provider,
        @Nullable List<UUID> users,
        @Nullable Integer refreshMinutes,
        @Nullable String returnTo) {

    String providerKey() {
        return provider == null || provider.isBlank() ? SandboxBankFeedProvider.KEY : provider;
    }

    boolean allows(UUID userId) {
        return enabled && (users == null || users.isEmpty() || users.contains(userId));
    }

    int minutesBetweenFetches() {
        return refreshMinutes == null ? 5 : refreshMinutes;
    }

    String returnUrl() {
        return returnTo == null || returnTo.isBlank() ? "relentless://money/feeds/done" : returnTo;
    }
}
