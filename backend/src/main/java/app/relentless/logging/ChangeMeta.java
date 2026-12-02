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
 */
public record ChangeMeta(
        ChangeOrigin origin,
        String description,
        String idempotencyKey,
        UUID conversationId,
        String sourceApp,
        String sourceDevice) {

    public static ChangeMeta of(ChangeOrigin origin) {
        return new ChangeMeta(origin, null, null, null, null, null);
    }

    public static ChangeMeta of(ChangeOrigin origin, String idempotencyKey) {
        return new ChangeMeta(origin, null, idempotencyKey, null, null, null);
    }

    public ChangeMeta withDescription(String text) {
        return new ChangeMeta(origin, text, idempotencyKey, conversationId, sourceApp, sourceDevice);
    }

    public ChangeMeta withConversation(UUID id) {
        return new ChangeMeta(origin, description, idempotencyKey, id, sourceApp, sourceDevice);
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
            case SYNC -> EntrySource.HEALTH_CONNECT;
            case WORKOUT -> EntrySource.WORKOUT;
            case SOURCE -> EntrySource.SOURCE;
        };
    }
}
