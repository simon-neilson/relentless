package app.relentless.logging;

import app.relentless.history.ChangeOrigin;
import java.util.UUID;

/**
 * Who or what is making a change, for its changeset (FR-HIST-01) and its entries' source.
 *
 * @param description a plain description for the history; made from the entries when null
 * @param idempotencyKey a retry with the same key changes nothing and returns the first result
 * @param conversationId the conversation that made the change, if any
 * @param sourceApp for synced records, the app they came from (FR-DEV-05)
 * @param sourceDevice for synced records, the device they came from
 * @param deviceHub for synced records, the hub they came through: Health Connect when null
 */
public record ChangeMeta(
        ChangeOrigin origin,
        String description,
        String idempotencyKey,
        UUID conversationId,
        String sourceApp,
        String sourceDevice,
        EntrySource deviceHub) {

    public ChangeMeta(
            ChangeOrigin origin,
            String description,
            String idempotencyKey,
            UUID conversationId,
            String sourceApp,
            String sourceDevice) {
        this(origin, description, idempotencyKey, conversationId, sourceApp, sourceDevice, null);
    }

    /** Synced records that came through this hub (FR-DEV-12). */
    public ChangeMeta withDeviceHub(EntrySource hub) {
        if (!hub.isDevice()) {
            throw new IllegalArgumentException("Not a device hub: " + hub);
        }
        return new ChangeMeta(origin, description, idempotencyKey, conversationId, sourceApp, sourceDevice, hub);
    }

    public static ChangeMeta of(ChangeOrigin origin) {
        return new ChangeMeta(origin, null, null, null, null, null);
    }

    public static ChangeMeta of(ChangeOrigin origin, String idempotencyKey) {
        return new ChangeMeta(origin, null, idempotencyKey, null, null, null);
    }

    public ChangeMeta withDescription(String text) {
        return new ChangeMeta(origin, text, idempotencyKey, conversationId, sourceApp, sourceDevice, deviceHub);
    }

    public ChangeMeta withConversation(UUID id) {
        return new ChangeMeta(origin, description, idempotencyKey, id, sourceApp, sourceDevice, deviceHub);
    }

    /** The source recorded on entries this change creates. */
    EntrySource source() {
        return switch (origin) {
            case CHAT, COACH, UNDO, REVERT -> EntrySource.CHAT;
            case FORM -> EntrySource.FORM;
            case PHOTO -> EntrySource.PHOTO;
            case IMPORT -> EntrySource.IMPORT;
            case BACKFILL -> EntrySource.BACKFILL;
            case ESTIMATE -> EntrySource.ESTIMATE;
            case SYNC -> deviceHub == null ? EntrySource.HEALTH_CONNECT : deviceHub;
            case WORKOUT -> EntrySource.WORKOUT;
            case SOURCE -> EntrySource.SOURCE;
        };
    }
}
