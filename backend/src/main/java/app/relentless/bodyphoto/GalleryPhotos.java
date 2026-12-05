package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoProblem;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Adds body photos from the gallery in one step, with no preview (FR-PHOTO-11). */
@Component
class GalleryPhotos {

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoService.class);

    private final BodyPhotoEngine engine;
    private final BodyPhotoViews views;
    private final BodyPhotoBasics basics;
    private final BodyPhotoRepository photos;
    private final ChangesetService changesets;
    private final BodyPhotoCheck check;
    private final FieldCipher cipher;
    private final JsonMapper json;

    GalleryPhotos(
            BodyPhotoEngine engine,
            BodyPhotoViews views,
            BodyPhotoBasics basics,
            BodyPhotoRepository photos,
            ChangesetService changesets,
            BodyPhotoCheck check,
            FieldCipher cipher,
            JsonMapper json) {
        this.engine = engine;
        this.views = views;
        this.basics = basics;
        this.photos = photos;
        this.changesets = changesets;
        this.check = check;
        this.cipher = cipher;
        this.json = json;
    }

    /**
     * Adds a photo from the gallery in one step (FR-PHOTO-11): finds its pose, processes it as {@link
     * BodyPhotoPreviews#process} does and saves it straight away, with no preview to confirm. The original is discarded
     * before this returns. The pose is best effort: a half-turned body gets the likelier pose, with a wider ±.
     *
     * @param occurredOn the day it was taken; today when null
     */
    BodyPhotosApi.BodyPhotoAdded add(UUID userId, byte[] bytes, LocalDate occurredOn, String idempotencyKey) {
        Optional<BodyPhotosApi.BodyPhotoAdded> done;
        Double heightMm;
        Double torsoShare;
        record Ready(Optional<BodyPhotosApi.BodyPhotoAdded> done, Double heightMm, Double torsoShare) {}
        try {
            Ready ready = basics.bound(userId, () -> {
                basics.requireConsents(userId);
                if (idempotencyKey != null) {
                    Optional<Changeset> earlier = changesets.findByIdempotencyKey(userId, idempotencyKey);
                    if (earlier.isPresent()) {
                        List<UUID> ids =
                                changesets.entityIds(userId, earlier.get().getId());
                        return new Ready(
                                Optional.of(new BodyPhotosApi.BodyPhotoAdded(
                                        earlier.get().getId(),
                                        views.view(userId, views.load(userId, ids.getFirst())),
                                        false,
                                        List.of(),
                                        basics.undoSeconds(userId))),
                                null,
                                null);
                    }
                }
                LocalDate today = basics.today(userId);
                BodyPhotoBasics.checkDate(occurredOn == null ? today : occurredOn, today);
                return new Ready(Optional.empty(), views.heightMm(userId), views.ownTorsoShare(userId));
            });
            done = ready.done();
            heightMm = ready.heightMm();
            torsoShare = ready.torsoShare();
        } catch (RuntimeException e) {
            Arrays.fill(bytes, (byte) 0);
            throw e;
        }
        if (done.isPresent()) {
            Arrays.fill(bytes, (byte) 0);
            return done.get();
        }
        BodyPhotoProcessor.Result result = engine.process(bytes, null, heightMm, torsoShare);
        BodyPose pose = result.figures().pose();
        record Saved(UUID changesetId, BodyPhotoView view, BodyFigures earlier, int undoSeconds) {}
        Saved saved = basics.bound(userId, () -> {
            LocalDate day = occurredOn == null ? basics.today(userId) : occurredOn;
            BodyFigures earlier = views.latestBefore(userId, pose, day, null)
                    .map(p -> views.figures(userId, p))
                    .orElse(null);
            UUID id = UUID.randomUUID();
            BodyPhoto photo = photos.save(new BodyPhoto(
                    id,
                    userId,
                    new BodyPhoto.State(day, null, pose, null, null, null),
                    cipher.encryptBytes(userId, BodyPhotoService.IMAGE_FIELD, result.png()),
                    cipher.encrypt(userId, BodyPhotoService.FIGURES_FIELD, json.writeValueAsString(result.figures()))));
            photos.flush();
            Changeset changeset = changesets.open(
                    userId, ChangeOrigin.PHOTO, "Body photo, " + BodyPhotoService.label(pose), idempotencyKey, null);
            changesets.record(changeset, BodyPhotoService.ENTITY, id, null, json.valueToTree(photo.state()));
            return new Saved(changeset.getId(), views.view(userId, photo), earlier, basics.undoSeconds(userId));
        });
        List<BodyPhotoProblem> problems = BodyPhotoEngine.advice(result);
        BodyPhotoEngine.cameraHeight(saved.earlier(), result.figures()).ifPresent(problems::add);
        Optional<List<BodyPhotoProblem>> checked = check.check(userId, result.png(), pose);
        checked.ifPresent(problems::addAll);
        log.info("Body photo added from the gallery, pose {}", BodyPhotoService.label(pose));
        return new BodyPhotosApi.BodyPhotoAdded(
                saved.changesetId(), saved.view(), checked.isPresent(), List.copyOf(problems), saved.undoSeconds());
    }
}
