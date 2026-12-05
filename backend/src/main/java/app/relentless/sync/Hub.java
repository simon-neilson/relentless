package app.relentless.sync;

import app.relentless.logging.EntrySource;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A phone's health hub, which watches, rings, scales and apps write to, and which the phone reads
 * (SPEC §4.14): Health Connect on Android, Apple Health on iPhone (FR-DEV-11). One account can sync
 * from both (FR-DEV-12). Each hub has its own record ids, change tokens and sync state, so the two
 * never meet except where their figures compete, by the same rules as any two apps (FR-DEV-06).
 */
@Schema(name = "SyncHub", enumAsRef = true, description = "A phone's health hub (FR-DEV-12)")
public enum Hub {
    HEALTH_CONNECT("health_connect", "Health Connect", EntrySource.HEALTH_CONNECT),
    APPLE_HEALTH("apple_health", "Apple Health", EntrySource.APPLE_HEALTH);

    private final String id;
    private final String label;
    private final EntrySource entrySource;

    Hub(String id, String label, EntrySource entrySource) {
        this.id = id;
        this.label = label;
        this.entrySource = entrySource;
    }

    /** As stored: {@code external_ref.source}, {@code sleep_session.source}, {@code health_sync_state.hub}. */
    public String id() {
        return id;
    }

    /** The hub's name, for the history and the audit. */
    public String label() {
        return label;
    }

    /** The source of the entries it brings in. */
    public EntrySource entrySource() {
        return entrySource;
    }

    /** The hub a stored id names, if it is one. Connected sources use other ids (SPEC §4.21). */
    public static java.util.Optional<Hub> ofId(String id) {
        for (Hub hub : values()) {
            if (hub.id.equals(id)) {
                return java.util.Optional.of(hub);
            }
        }
        return java.util.Optional.empty();
    }
}
