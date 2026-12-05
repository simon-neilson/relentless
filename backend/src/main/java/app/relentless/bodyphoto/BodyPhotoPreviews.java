package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPreview;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoProblem;
import app.relentless.common.crypto.FieldCipher;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Takes a body photo for a preview (FR-PHOTO-03 to FR-PHOTO-06): processes it in memory and holds
 * the result, encrypted, until Save. The original is discarded before this returns.
 */
@Component
class BodyPhotoPreviews {

    static final Duration PREVIEW_KEPT = Duration.ofMinutes(15);

    private final BodyPhotoEngine engine;
    private final BodyPhotoViews views;
    private final BodyPhotoBasics basics;
    private final BodyPhotoPendingRepository pending;
    private final BodyPhotoCheck check;
    private final FieldCipher cipher;
    private final JsonMapper json;

    BodyPhotoPreviews(
            BodyPhotoEngine engine,
            BodyPhotoViews views,
            BodyPhotoBasics basics,
            BodyPhotoPendingRepository pending,
            BodyPhotoCheck check,
            FieldCipher cipher,
            JsonMapper json) {
        this.engine = engine;
        this.views = views;
        this.basics = basics;
        this.pending = pending;
        this.check = check;
        this.cipher = cipher;
        this.json = json;
    }

    /**
     * Processes a photo in memory and holds the result for Save. The original is discarded before
     * this returns, whether it worked or not.
     */
    BodyPhotoPreview process(UUID userId, byte[] bytes, BodyPose chosen) {
        record Person(Double heightMm, Double torsoShare) {}
        Person person;
        try {
            person = basics.bound(userId, () -> {
                basics.requireConsents(userId);
                return new Person(views.heightMm(userId), views.ownTorsoShare(userId));
            });
        } catch (RuntimeException e) {
            Arrays.fill(bytes, (byte) 0);
            throw e;
        }
        BodyPhotoProcessor.Result result = engine.process(bytes, chosen, person.heightMm(), person.torsoShare());
        // A photo that clearly shows the other pose is measured as that one.
        BodyPose pose = result.figures().pose();
        UUID token = UUID.randomUUID();
        basics.bound(userId, () -> {
            Instant now = basics.now();
            pending.deleteExpired(userId, now);
            return pending.save(new BodyPhotoPending(
                    token,
                    userId,
                    cipher.encryptBytes(userId, BodyPhotoService.IMAGE_FIELD, result.png()),
                    cipher.encrypt(userId, BodyPhotoService.FIGURES_FIELD, json.writeValueAsString(result.figures())),
                    now.plus(PREVIEW_KEPT)));
        });
        record Previous(UUID id, BodyFigures figures) {}
        Optional<Previous> previous = basics.bound(
                userId,
                () -> views.latestBefore(userId, pose, null, null)
                        .map(p -> new Previous(p.getId(), views.figures(userId, p))));
        BodyFigures earlier = previous.map(Previous::figures).orElse(null);
        List<BodyPhotoProblem> problems = BodyPhotoEngine.advice(result);
        BodyPhotoEngine.cameraHeight(earlier, result.figures()).ifPresent(problems::add);
        Optional<List<BodyPhotoProblem>> checked = check.check(userId, result.png(), pose);
        checked.ifPresent(problems::addAll);
        return new BodyPhotoPreview(
                token,
                pose,
                Base64.getEncoder().encodeToString(result.png()),
                BodyPhotoViews.levels(result.figures()),
                BodyPhotoViews.frame(result.figures()),
                previous.map(Previous::id).orElse(null),
                earlier == null ? List.of() : BodyPhotoMeasures.changes(earlier, result.figures()),
                checked.isPresent(),
                List.copyOf(problems));
    }
}
