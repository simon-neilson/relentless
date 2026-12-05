package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChangeResult;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPatch;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoSaveRequest;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Body photos as Log entries (FR-PHOTO-07): saved, dated, edited, deleted with undo, restored, erased for good. */
@Component
class BodyPhotoEntries {

    private final BodyPhotoRepository photos;
    private final BodyPhotoPendingRepository pending;
    private final KeptBodyPhotoAnalysisRepository analyses;
    private final ChangesetService changesets;
    private final AuditService audit;
    private final BodyPhotoViews views;
    private final BodyPhotoBasics basics;
    private final JsonMapper json;

    BodyPhotoEntries(
            BodyPhotoRepository photos,
            BodyPhotoPendingRepository pending,
            KeptBodyPhotoAnalysisRepository analyses,
            ChangesetService changesets,
            AuditService audit,
            BodyPhotoViews views,
            BodyPhotoBasics basics,
            JsonMapper json) {
        this.photos = photos;
        this.pending = pending;
        this.analyses = analyses;
        this.changesets = changesets;
        this.audit = audit;
        this.views = views;
        this.basics = basics;
        this.json = json;
    }

    BodyPhotoChangeResult save(UUID userId, BodyPhotoSaveRequest request, String idempotencyKey) {
        basics.requireConsents(userId);
        if (idempotencyKey != null) {
            Optional<Changeset> done = changesets.findByIdempotencyKey(userId, idempotencyKey);
            if (done.isPresent()) {
                List<UUID> ids = changesets.entityIds(userId, done.get().getId());
                return new BodyPhotoChangeResult(
                        done.get().getId(),
                        views.view(userId, views.load(userId, ids.getFirst())),
                        basics.undoSeconds(userId));
            }
        }
        BodyPhotoPending held = pending.findByIdAndUserId(request.token(), userId)
                .filter(p -> p.getExpiresAt().isAfter(basics.now()))
                .orElseThrow(() -> Problems.of(HttpStatus.GONE, "That photo is no longer held. Take it again."));
        BodyFigures heldFigures = views.heldFigures(userId, held.getFigures());
        ZoneId zone = basics.zone(userId);
        LocalDate today = basics.today(userId);
        LocalDate day = request.occurredOn() == null ? today : request.occurredOn();
        BodyPhotoBasics.checkDate(day, today);
        BodyPose pose = request.pose() == null ? heldFigures.pose() : request.pose();
        UUID id = UUID.randomUUID();
        BodyPhoto.State state = new BodyPhoto.State(
                day,
                BodyPhotoBasics.at(day, request.time(), zone),
                pose,
                BodyPhotoBasics.blankToNull(request.note()),
                null,
                null);
        BodyPhoto photo = photos.save(new BodyPhoto(
                id,
                userId,
                state,
                // Already encrypted for this user under the same fields.
                held.getImage(),
                held.getFigures()));
        photos.flush();
        pending.delete(held);
        Changeset changeset = changesets.open(
                userId, ChangeOrigin.PHOTO, "Body photo, " + BodyPhotoService.label(pose), idempotencyKey, null);
        changesets.record(changeset, BodyPhotoService.ENTITY, id, null, json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), views.view(userId, photo), basics.undoSeconds(userId));
    }

    BodyPhotoChangeResult update(UUID userId, UUID id, BodyPhotoPatch patch) {
        basics.requireHealthDataConsent(userId);
        BodyPhoto photo = views.load(userId, id);
        if (photo.isDeleted()) {
            throw Problems.conflict("That photo has been deleted. Restore it first.");
        }
        BodyPhoto.State before = photo.state();
        ZoneId zone = basics.zone(userId);
        LocalDate day = patch.occurredOn() == null ? before.occurredOn() : patch.occurredOn();
        if (patch.occurredOn() != null) {
            BodyPhotoBasics.checkDate(day, basics.today(userId));
        }
        LocalTime time = Boolean.TRUE.equals(patch.clearTime())
                ? null
                : patch.time() != null ? patch.time() : BodyPhotoBasics.localTime(before.occurredAt(), zone);
        BodyPhoto.State after = new BodyPhoto.State(
                day,
                BodyPhotoBasics.at(day, time, zone),
                patch.pose() == null ? before.pose() : patch.pose(),
                patch.note() == null ? before.note() : BodyPhotoBasics.blankToNull(patch.note()),
                null,
                null);
        if (after.equals(before)) {
            return new BodyPhotoChangeResult(null, views.view(userId, photo), basics.undoSeconds(userId));
        }
        photo.apply(after);
        photos.flush();
        Changeset changeset = changesets.open(userId, ChangeOrigin.FORM, "Changed body photo", null, null);
        changesets.record(
                changeset, BodyPhotoService.ENTITY, id, json.valueToTree(before), json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), views.view(userId, photo), basics.undoSeconds(userId));
    }

    BodyPhotoChangeResult setDeleted(UUID userId, UUID id, boolean delete) {
        basics.requireHealthDataConsent(userId);
        BodyPhoto photo = views.load(userId, id);
        if (!delete && photo.isPurged()) {
            throw Problems.conflict("That photo was erased for good, so it can't be restored.");
        }
        if (photo.isDeleted() == delete) {
            return new BodyPhotoChangeResult(null, views.view(userId, photo), basics.undoSeconds(userId));
        }
        BodyPhoto.State before = photo.state();
        BodyPhoto.State after = new BodyPhoto.State(
                before.occurredOn(),
                before.occurredAt(),
                before.pose(),
                before.note(),
                delete ? basics.now() : null,
                null);
        photo.apply(after);
        photos.flush();
        Changeset changeset = changesets.open(
                userId, ChangeOrigin.FORM, (delete ? "Deleted" : "Restored") + " body photo", null, null);
        changesets.record(
                changeset, BodyPhotoService.ENTITY, id, json.valueToTree(before), json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), views.view(userId, photo), basics.undoSeconds(userId));
    }

    /** Erases the image and figures now (Delete for good). There's no undo. */
    BodyPhotoView erase(UUID userId, UUID id) {
        BodyPhoto photo = views.load(userId, id);
        if (!photo.isPurged()) {
            photo.purge(basics.now());
            photos.flush();
            analyses.deleteForPhoto(userId, id);
            audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTO_ERASED, BodyPhotoService.ENTITY, id);
        }
        return views.view(userId, photo);
    }
}
