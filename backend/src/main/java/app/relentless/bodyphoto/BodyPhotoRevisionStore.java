package app.relentless.bodyphoto;

import app.relentless.history.RevisionStore;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * How the history reads and writes body photos (FR-PHOTO-07, FR-HIST-01 to FR-HIST-03). Only a photo's
 * details move; its image never goes into the history, and an erased one stays erased.
 */
@Component
class BodyPhotoRevisionStore implements RevisionStore {

    private final BodyPhotoRepository photos;
    private final JsonMapper json;
    private final Clock clock;

    BodyPhotoRevisionStore(BodyPhotoRepository photos, JsonMapper json, Clock clock) {
        this.photos = photos;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public String entityType() {
        return BodyPhotoService.ENTITY;
    }

    @Override
    public Optional<JsonNode> current(UUID userId, UUID id) {
        return photos.findByIdAndUserId(id, userId).map(p -> json.valueToTree(p.state()));
    }

    @Override
    public void apply(UUID userId, UUID id, JsonNode state) {
        Optional<BodyPhoto> found = photos.findByIdAndUserId(id, userId);
        if (found.isEmpty()) {
            // A photo can't be recreated from its history: the image was never in it.
            return;
        }
        BodyPhoto photo = found.get();
        if (state == null) {
            if (!photo.isDeleted()) {
                BodyPhoto.State s = photo.state();
                photo.apply(new BodyPhoto.State(
                        s.occurredOn(),
                        s.occurredAt(),
                        s.pose(),
                        s.note(),
                        clock.instant().truncatedTo(ChronoUnit.MICROS),
                        s.purgedAt()));
            }
        } else {
            photo.apply(json.treeToValue(state, BodyPhoto.State.class));
        }
        photos.flush();
    }

    @Override
    public boolean isDeleted(JsonNode state) {
        return state != null
                && !state.path("deletedAt").isNull()
                && !state.path("deletedAt").isMissingNode();
    }

    @Override
    public Optional<LocalDate> occurredOn(JsonNode state) {
        JsonNode day = state.path("occurredOn");
        return day.isMissingNode() || day.isNull() ? Optional.empty() : Optional.of(LocalDate.parse(day.asString()));
    }

    @Override
    public String describe(UUID userId, JsonNode state) {
        return "Body photo, " + state.path("pose").asString("photo").toLowerCase(java.util.Locale.ROOT);
    }
}
