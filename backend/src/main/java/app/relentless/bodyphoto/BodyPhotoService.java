package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChange;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChangeResult;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoConsentView;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoFrame;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoLevel;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPatch;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPreview;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoProblem;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoSaveRequest;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentApi;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.EntrySource;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import jakarta.annotation.PreDestroy;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Body progress photos (SPEC §4.17): consent, processing in memory, and the Log entry treatment
 * (dated, edited, deleted with undo, restored, erased for good).
 *
 * <p>The original photo lives only in this request's memory: it's decoded, processed and its pixels
 * cleared, never written anywhere or logged. Only the processed image and its figures are kept,
 * encrypted with the user's data key.
 */
@Service
public class BodyPhotoService {

    static final String ENTITY = "body_photo";
    static final String IMAGE_FIELD = "body_photo.image";
    static final String FIGURES_FIELD = "body_photo.figures";

    static final int MAX_BYTES = 10 * 1024 * 1024;
    /** A small file can claim a huge picture; refuse to decode one bigger than any phone takes. */
    static final long MAX_SOURCE_PIXELS = 120_000_000L;
    /** Photos are shrunk to this on their long edge before processing. */
    static final int MAX_EDGE = 2400;

    static final Duration PREVIEW_KEPT = Duration.ofMinutes(15);

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoService.class);

    private final BodyPhotoRepository photos;
    private final PoseModels models;
    private final BodyPhotoCheck check;
    private final FieldCipher cipher;
    private final ConsentService consents;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final SettingsService settings;
    private final AuditService audit;
    private final AppUserRepository users;
    private final SealedValues sealed;
    private final EntryService entries;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate transactions;

    /**
     * One photo at a time: the model and a full-size photo take real memory on a small server. A
     * photo waits up to 60 seconds for the one before it.
     */
    private final Semaphore processing = new Semaphore(1);

    /** The one thread photos are processed on (see {@link #run}). */
    private final ExecutorService processor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("body-photo-processing").daemon(true).factory());

    /**
     * Processed photos waiting for Save, encrypted. Never the original. In the database, not memory,
     * so a save reaching another instance, or coming after a restart, still finds its photo.
     */
    private final BodyPhotoPendingRepository pending;

    /** Fat and muscle analyses (FR-PHOTO-12): erased with the images they read. */
    private final KeptBodyPhotoAnalysisRepository analyses;

    BodyPhotoService(
            BodyPhotoRepository photos,
            BodyPhotoPendingRepository pending,
            KeptBodyPhotoAnalysisRepository analyses,
            PoseModels models,
            BodyPhotoCheck check,
            FieldCipher cipher,
            ConsentService consents,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            SettingsService settings,
            AuditService audit,
            AppUserRepository users,
            SealedValues sealed,
            EntryService entries,
            JsonMapper json,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.photos = photos;
        this.pending = pending;
        this.analyses = analyses;
        this.models = models;
        this.check = check;
        this.cipher = cipher;
        this.consents = consents;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.settings = settings;
        this.audit = audit;
        this.users = users;
        this.sealed = sealed;
        this.entries = entries;
        this.json = json;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    // --- Consent (FR-PHOTO-01) ---

    @Transactional(readOnly = true)
    public BodyPhotoConsentView consent(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return consentView(userId);
    }

    @Transactional
    public BodyPhotoConsentView grantConsent(UUID userId, int version) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        consents.grantBound(userId, ConsentKind.BODY_PHOTOS, version);
        return consentView(userId);
    }

    /** Withdraws the consent and erases every body photo for good. */
    @Transactional
    public BodyPhotoConsentView withdrawConsent(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        consents.withdrawBound(userId, ConsentKind.BODY_PHOTOS);
        Instant now = now();
        int erased = 0;
        for (BodyPhoto photo : photos.findByUserId(userId)) {
            if (!photo.isPurged()) {
                photo.purge(now);
                erased++;
            }
        }
        pending.deleteAllForUser(userId);
        analyses.deleteAllForUser(userId);
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_ERASED, ENTITY, null);
        log.info("Body photo consent withdrawn; {} photos erased", erased);
        return consentView(userId);
    }

    private BodyPhotoConsentView consentView(UUID userId) {
        ConsentApi.ConsentStatus status = consents.statusBound(userId, ConsentKind.BODY_PHOTOS);
        return new BodyPhotoConsentView(status.current(), status.currentVersion(), status.grantedVersion());
    }

    // --- Processing (FR-PHOTO-03 to FR-PHOTO-06) ---

    /**
     * Processes a photo in memory and holds the result for Save. The original is discarded before
     * this returns, whether it worked or not.
     */
    public BodyPhotoPreview process(UUID userId, byte[] bytes, BodyPose chosen) {
        record Person(Double heightMm, Double torsoShare) {}
        Person person;
        try {
            person = bound(userId, () -> {
                requireConsents(userId);
                AppUser user = users.findById(userId).orElseThrow();
                return new Person(
                        user.getHeightCm(sealed) == null
                                ? null
                                : user.getHeightCm(sealed).doubleValue() * 10,
                        ownTorsoShare(userId));
            });
        } catch (RuntimeException e) {
            Arrays.fill(bytes, (byte) 0);
            throw e;
        }
        BodyPhotoProcessor.Result result = run(bytes, chosen, person.heightMm(), person.torsoShare());
        // A photo that clearly shows the other pose is measured as that one.
        BodyPose pose = result.figures().pose();
        UUID token = UUID.randomUUID();
        bound(userId, () -> {
            Instant now = now();
            pending.deleteExpired(userId, now);
            return pending.save(new BodyPhotoPending(
                    token,
                    userId,
                    cipher.encryptBytes(userId, IMAGE_FIELD, result.png()),
                    cipher.encrypt(userId, FIGURES_FIELD, json.writeValueAsString(result.figures())),
                    now.plus(PREVIEW_KEPT)));
        });
        record Previous(UUID id, BodyFigures figures) {}
        Optional<Previous> previous = bound(
                userId,
                () -> latestBefore(userId, pose, null, null).map(p -> new Previous(p.getId(), figures(userId, p))));
        BodyFigures earlier = previous.map(Previous::figures).orElse(null);
        List<BodyPhotoProblem> problems = advice(result);
        cameraHeight(earlier, result.figures()).ifPresent(problems::add);
        Optional<List<BodyPhotoProblem>> checked = check.check(userId, result.png(), pose);
        checked.ifPresent(problems::addAll);
        return new BodyPhotoPreview(
                token,
                pose,
                Base64.getEncoder().encodeToString(result.png()),
                levels(result.figures()),
                frame(result.figures()),
                previous.map(Previous::id).orElse(null),
                earlier == null ? List.of() : BodyPhotoMeasures.changes(earlier, result.figures()),
                checked.isPresent(),
                List.copyOf(problems));
    }

    /**
     * Adds a photo from the gallery in one step (FR-PHOTO-11): finds its pose, processes it as {@link
     * #process} does and saves it straight away, with no preview to confirm. The original is discarded
     * before this returns. The pose is best effort: a half-turned body gets the likelier pose, with a wider ±.
     *
     * @param occurredOn the day it was taken; today when null
     */
    public BodyPhotosApi.BodyPhotoAdded add(UUID userId, byte[] bytes, LocalDate occurredOn, String idempotencyKey) {
        Optional<BodyPhotosApi.BodyPhotoAdded> done;
        Double heightMm;
        Double torsoShare;
        record Ready(Optional<BodyPhotosApi.BodyPhotoAdded> done, Double heightMm, Double torsoShare) {}
        try {
            Ready ready = bound(userId, () -> {
                requireConsents(userId);
                if (idempotencyKey != null) {
                    Optional<Changeset> earlier = changesets.findByIdempotencyKey(userId, idempotencyKey);
                    if (earlier.isPresent()) {
                        List<UUID> ids =
                                changesets.entityIds(userId, earlier.get().getId());
                        return new Ready(
                                Optional.of(new BodyPhotosApi.BodyPhotoAdded(
                                        earlier.get().getId(),
                                        view(userId, load(userId, ids.getFirst())),
                                        false,
                                        List.of(),
                                        undoSeconds(userId))),
                                null,
                                null);
                    }
                }
                LocalDate today = entries.currentDay(userId);
                checkDate(occurredOn == null ? today : occurredOn, today);
                AppUser user = users.findById(userId).orElseThrow();
                return new Ready(
                        Optional.empty(),
                        user.getHeightCm(sealed) == null
                                ? null
                                : user.getHeightCm(sealed).doubleValue() * 10,
                        ownTorsoShare(userId));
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
        BodyPhotoProcessor.Result result = run(bytes, null, heightMm, torsoShare);
        BodyPose pose = result.figures().pose();
        record Saved(UUID changesetId, BodyPhotoView view, BodyFigures earlier, int undoSeconds) {}
        Saved saved = bound(userId, () -> {
            LocalDate day = occurredOn == null ? entries.currentDay(userId) : occurredOn;
            BodyFigures earlier = latestBefore(userId, pose, day, null)
                    .map(p -> figures(userId, p))
                    .orElse(null);
            UUID id = UUID.randomUUID();
            BodyPhoto photo = photos.save(new BodyPhoto(
                    id,
                    userId,
                    new BodyPhoto.State(day, null, pose, null, null, null),
                    cipher.encryptBytes(userId, IMAGE_FIELD, result.png()),
                    cipher.encrypt(userId, FIGURES_FIELD, json.writeValueAsString(result.figures()))));
            photos.flush();
            Changeset changeset =
                    changesets.open(userId, ChangeOrigin.PHOTO, "Body photo, " + label(pose), idempotencyKey, null);
            changesets.record(changeset, ENTITY, id, null, json.valueToTree(photo.state()));
            return new Saved(changeset.getId(), view(userId, photo), earlier, undoSeconds(userId));
        });
        List<BodyPhotoProblem> problems = advice(result);
        cameraHeight(saved.earlier(), result.figures()).ifPresent(problems::add);
        Optional<List<BodyPhotoProblem>> checked = check.check(userId, result.png(), pose);
        checked.ifPresent(problems::addAll);
        log.info("Body photo added from the gallery, pose {}", label(pose));
        return new BodyPhotosApi.BodyPhotoAdded(
                saved.changesetId(), saved.view(), checked.isPresent(), List.copyOf(problems), saved.undoSeconds());
    }

    /** How many of the person's latest whole-body photos give their own torso share. */
    static final int OWN_TORSO_PHOTOS = 5;

    /**
     * The person's own shoulders-to-hips share of their height: the median over their latest
     * whole-body photos, the ruler for a photo with the head or feet out of frame. Null when they
     * have none yet.
     */
    private Double ownTorsoShare(UUID userId) {
        List<BodyPhoto> live = photos.findLive(userId);
        List<Double> shares = new ArrayList<>();
        for (int i = live.size() - 1; i >= 0 && shares.size() < OWN_TORSO_PHOTOS; i--) {
            BodyFigures f = figures(userId, live.get(i));
            Double share = f == null ? null : f.torsoShare();
            if (share != null && share > 0) {
                shares.add(share);
            }
        }
        if (shares.isEmpty()) {
            return null;
        }
        shares.sort(Double::compare);
        return shares.get(shares.size() / 2);
    }

    /** What processing found that makes the photo less certain, as advice beside it. */
    private static List<BodyPhotoProblem> advice(BodyPhotoProcessor.Result result) {
        List<BodyPhotoProblem> out = new ArrayList<>();
        for (BodyPhotoProcessor.Advice a : result.advice()) {
            out.add(new BodyPhotoProblem(a.code(), a.text()));
        }
        return out;
    }

    /**
     * Legs against torso change by more than this share when the camera is at another height, which
     * stretches or squashes the body and makes figures disagree.
     */
    static final double CAMERA_HEIGHT_CHANGE = 0.05;

    /** Advice when the camera looks higher or lower than for the last photo of the pose. */
    static Optional<BodyPhotoProblem> cameraHeight(BodyFigures earlier, BodyFigures later) {
        Double before = earlier == null ? null : earlier.legs();
        Double after = later.legs();
        if (before == null || after == null || before <= 0) {
            return Optional.empty();
        }
        double change = after / before - 1;
        if (Math.abs(change) <= CAMERA_HEIGHT_CHANGE) {
            return Optional.empty();
        }
        return Optional.of(new BodyPhotoProblem(
                "CAMERA_HEIGHT",
                "The camera looks " + (change > 0 ? "lower" : "higher")
                        + " than last time. Keep it at the same height, about your waist."));
    }

    /**
     * Decodes and processes a photo on the one processing thread, one photo at a time, and zeroes the
     * original. The pose model and the codecs allocate outside the Java heap, and the C library keeps a
     * separate pool for each thread that has used it, so processing on one thread keeps one pool,
     * and what it freed is handed back after each photo (1 Dec 2026: a batch of gallery photos
     * pushed the 1 GiB server over its limit).
     */
    private BodyPhotoProcessor.Result run(byte[] bytes, BodyPose pose, Double heightMm, Double ownTorsoShare) {
        try {
            if (!processing.tryAcquire(60, TimeUnit.SECONDS)) {
                Arrays.fill(bytes, (byte) 0);
                throw Problems.of(
                        HttpStatus.SERVICE_UNAVAILABLE, "Busy processing another photo. Try again in a moment.");
            }
        } catch (InterruptedException e) {
            Arrays.fill(bytes, (byte) 0);
            Thread.currentThread().interrupt();
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted. Try again.");
        }
        try {
            return processor
                    .submit(KeyUnlock.carry(() -> processNow(bytes, pose, heightMm, ownTorsoShare)))
                    .get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted. Try again.");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            if (e.getCause() instanceof Error cause) {
                throw cause;
            }
            throw new IllegalStateException("Processing a body photo failed", e.getCause());
        } finally {
            Arrays.fill(bytes, (byte) 0);
            processing.release();
        }
    }

    private BodyPhotoProcessor.Result processNow(byte[] bytes, BodyPose pose, Double heightMm, Double ownTorsoShare) {
        int[] argb = null;
        try {
            int[] size = new int[2];
            argb = decode(bytes, size);
            Arrays.fill(bytes, (byte) 0);
            try (PoseLandmarker landmarker = models.open()) {
                return new BodyPhotoProcessor(landmarker)
                        .process(argb, size[0], size[1], pose, heightMm, ownTorsoShare);
            }
        } catch (BodyPhotoProcessor.Unusable e) {
            ErrorProblem problem = new ErrorProblem(e.reason(), e.getMessage());
            throw problem.exception();
        } finally {
            Arrays.fill(bytes, (byte) 0);
            if (argb != null) {
                Arrays.fill(argb, 0);
            }
            NativeHeap.trim();
        }
    }

    @PreDestroy
    void stopProcessing() {
        processor.shutdownNow();
    }

    /** A refusal the app can explain: {@code reason} says what to fix. */
    private record ErrorProblem(String reason, String message) {
        org.springframework.web.ErrorResponseException exception() {
            org.springframework.web.ErrorResponseException e = Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, message);
            e.getBody().setProperty("reason", reason);
            return e;
        }
    }

    /** Decodes a JPEG or PNG into pixels, shrunk to {@link #MAX_EDGE}. */
    static int[] decode(byte[] bytes, int[] size) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw Problems.badRequest("A photo must be under 10 MB.");
        }
        BufferedImage image;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw Problems.badRequest("That isn't a photo we can read. Send a JPEG or PNG.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_SOURCE_PIXELS) {
                    throw Problems.badRequest("That photo is too large.");
                }
                image = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw Problems.badRequest("That photo couldn't be read.");
        }
        int w = image.getWidth();
        int h = image.getHeight();
        int longEdge = Math.max(w, h);
        if (longEdge > MAX_EDGE) {
            double k = (double) MAX_EDGE / longEdge;
            int nw = Math.max(1, (int) Math.round(w * k));
            int nh = Math.max(1, (int) Math.round(h * k));
            BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = scaled.createGraphics();
            try {
                g.drawImage(image.getScaledInstance(nw, nh, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
            } finally {
                g.dispose();
            }
            image.flush();
            image = scaled;
            w = nw;
            h = nh;
        }
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        image.flush();
        size[0] = w;
        size[1] = h;
        return argb;
    }

    // --- Saving and changing: Log entry treatment (FR-PHOTO-07) ---

    @Transactional
    public BodyPhotoChangeResult save(UUID userId, BodyPhotoSaveRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        requireConsents(userId);
        if (idempotencyKey != null) {
            Optional<Changeset> done = changesets.findByIdempotencyKey(userId, idempotencyKey);
            if (done.isPresent()) {
                List<UUID> ids = changesets.entityIds(userId, done.get().getId());
                return new BodyPhotoChangeResult(
                        done.get().getId(), view(userId, load(userId, ids.getFirst())), undoSeconds(userId));
            }
        }
        BodyPhotoPending held = pending.findByIdAndUserId(request.token(), userId)
                .filter(p -> p.getExpiresAt().isAfter(now()))
                .orElseThrow(() -> Problems.of(HttpStatus.GONE, "That photo is no longer held. Take it again."));
        BodyFigures heldFigures =
                json.readValue(cipher.decrypt(userId, FIGURES_FIELD, held.getFigures()), BodyFigures.class);
        ZoneId zone = zone(userId);
        LocalDate today = entries.currentDay(userId);
        LocalDate day = request.occurredOn() == null ? today : request.occurredOn();
        checkDate(day, today);
        BodyPose pose = request.pose() == null ? heldFigures.pose() : request.pose();
        UUID id = UUID.randomUUID();
        BodyPhoto.State state =
                new BodyPhoto.State(day, at(day, request.time(), zone), pose, blankToNull(request.note()), null, null);
        BodyPhoto photo = photos.save(new BodyPhoto(
                id,
                userId,
                state,
                // Already encrypted for this user under the same fields.
                held.getImage(),
                held.getFigures()));
        photos.flush();
        pending.delete(held);
        Changeset changeset =
                changesets.open(userId, ChangeOrigin.PHOTO, "Body photo, " + label(pose), idempotencyKey, null);
        changesets.record(changeset, ENTITY, id, null, json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), view(userId, photo), undoSeconds(userId));
    }

    @Transactional
    public BodyPhotoChangeResult update(UUID userId, UUID id, BodyPhotoPatch patch) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        BodyPhoto photo = load(userId, id);
        if (photo.isDeleted()) {
            throw Problems.conflict("That photo has been deleted. Restore it first.");
        }
        BodyPhoto.State before = photo.state();
        ZoneId zone = zone(userId);
        LocalDate day = patch.occurredOn() == null ? before.occurredOn() : patch.occurredOn();
        if (patch.occurredOn() != null) {
            checkDate(day, entries.currentDay(userId));
        }
        LocalTime time = Boolean.TRUE.equals(patch.clearTime())
                ? null
                : patch.time() != null ? patch.time() : localTime(before.occurredAt(), zone);
        BodyPhoto.State after = new BodyPhoto.State(
                day,
                at(day, time, zone),
                patch.pose() == null ? before.pose() : patch.pose(),
                patch.note() == null ? before.note() : blankToNull(patch.note()),
                null,
                null);
        if (after.equals(before)) {
            return new BodyPhotoChangeResult(null, view(userId, photo), undoSeconds(userId));
        }
        photo.apply(after);
        photos.flush();
        Changeset changeset = changesets.open(userId, ChangeOrigin.FORM, "Changed body photo", null, null);
        changesets.record(changeset, ENTITY, id, json.valueToTree(before), json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), view(userId, photo), undoSeconds(userId));
    }

    /** Soft-deletes: Undo and Restore bring it back until it's purged. */
    @Transactional
    public BodyPhotoChangeResult delete(UUID userId, UUID id) {
        return setDeleted(userId, id, true);
    }

    @Transactional
    public BodyPhotoChangeResult restore(UUID userId, UUID id) {
        return setDeleted(userId, id, false);
    }

    private BodyPhotoChangeResult setDeleted(UUID userId, UUID id, boolean delete) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        BodyPhoto photo = load(userId, id);
        if (!delete && photo.isPurged()) {
            throw Problems.conflict("That photo was erased for good, so it can't be restored.");
        }
        if (photo.isDeleted() == delete) {
            return new BodyPhotoChangeResult(null, view(userId, photo), undoSeconds(userId));
        }
        BodyPhoto.State before = photo.state();
        BodyPhoto.State after = new BodyPhoto.State(
                before.occurredOn(), before.occurredAt(), before.pose(), before.note(), delete ? now() : null, null);
        photo.apply(after);
        photos.flush();
        Changeset changeset = changesets.open(
                userId, ChangeOrigin.FORM, (delete ? "Deleted" : "Restored") + " body photo", null, null);
        changesets.record(changeset, ENTITY, id, json.valueToTree(before), json.valueToTree(photo.state()));
        return new BodyPhotoChangeResult(changeset.getId(), view(userId, photo), undoSeconds(userId));
    }

    /** Erases the image and figures now (Delete for good). There's no undo. */
    @Transactional
    public BodyPhotoView erase(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        BodyPhoto photo = load(userId, id);
        if (!photo.isPurged()) {
            photo.purge(now());
            photos.flush();
            analyses.deleteForPhoto(userId, id);
            audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTO_ERASED, ENTITY, id);
        }
        return view(userId, photo);
    }

    // --- Reading (FR-PHOTO-07, FR-PHOTO-09) ---

    @Transactional
    public BodyPhotosApi.BodyPhotosResponse list(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        rowLevelSecurity.bindUser(userId);
        LocalDate last = to == null ? from : to;
        // No cap on the span: the photos screen asks for every photo a person has, and there are few.
        if (last.isBefore(from)) {
            throw Problems.badRequest("The range ends before it starts: " + from + " to " + last + ".");
        }
        List<BodyPhotoView> views = viewsBound(userId, from, last, includeDeleted);
        if (!views.isEmpty()) {
            audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, ENTITY, null);
        }
        return new BodyPhotosApi.BodyPhotosResponse(views);
    }

    @Transactional
    public BodyPhotoView get(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        BodyPhoto photo = load(userId, id);
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, ENTITY, id);
        return view(userId, photo);
    }

    /** The processed image, a PNG. Every view is audited (FR-PHOTO-09). */
    @Transactional
    public byte[] image(UUID userId, UUID id, AuditActor actor) {
        rowLevelSecurity.bindUser(userId);
        return imageBound(userId, id, actor);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public byte[] imageBound(UUID userId, UUID id, AuditActor actor) {
        BodyPhoto photo = load(userId, id);
        if (photo.isPurged()) {
            throw Problems.of(HttpStatus.GONE, "That photo was erased for good.");
        }
        audit.record(userId, actor, AuditAction.BODY_PHOTO_VIEWED, ENTITY, id);
        return cipher.decryptBytes(userId, IMAGE_FIELD, photo.getImage());
    }

    @Transactional
    public BodyPhotosApi.BodyPhotoComparison compare(UUID userId, UUID a, UUID b) {
        rowLevelSecurity.bindUser(userId);
        BodyPhoto first = load(userId, a);
        BodyPhoto second = load(userId, b);
        if (first.getPose() != second.getPose()) {
            throw Problems.badRequest("Compare two photos of the same pose.");
        }
        if (first.isPurged() || second.isPurged()) {
            throw Problems.of(HttpStatus.GONE, "One of those photos was erased for good.");
        }
        Comparator<BodyPhoto> order = Comparator.comparing(BodyPhoto::getOccurredOn)
                .thenComparing(BodyPhoto::getOccurredAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(BodyPhoto::getCreatedAt);
        BodyPhoto earlier = order.compare(first, second) <= 0 ? first : second;
        BodyPhoto later = earlier == first ? second : first;
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, ENTITY, null);
        return new BodyPhotosApi.BodyPhotoComparison(
                view(userId, earlier),
                view(userId, later),
                BodyPhotoMeasures.changes(figures(userId, earlier), figures(userId, later)));
    }

    /** Views of the photos dated in a range, for callers bound to the user (the coach's tool). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<BodyPhotoView> viewsBound(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        Context context = context(userId);
        return photos.findInRange(userId, from, to, includeDeleted).stream()
                .map(p -> view(context, p))
                .toList();
    }

    /**
     * A measurement logged near a photo's day, for the coach to read beside it.
     *
     * @param daysAway how many days from the photo's day; the further, the less it says about the photo
     */
    public record NearbyMeasurement(
            String type, BigDecimal value, String unit, LocalDate on, long daysAway, EntrySource source) {}

    /**
     * For each photo, the nearest measurement of each type (weight, waist and so on) logged within
     * {@code bodyPhotos.calibrationDays} of its day.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<UUID, List<NearbyMeasurement>> nearbyBound(UUID userId, List<BodyPhotoView> views) {
        Map<UUID, List<NearbyMeasurement>> out = new HashMap<>();
        if (views.isEmpty()) {
            return out;
        }
        int days = settings.value(userId, "bodyPhotos.calibrationDays").asInt(3);
        LocalDate first = views.stream()
                .map(BodyPhotoView::occurredOn)
                .min(LocalDate::compareTo)
                .orElseThrow();
        LocalDate last = views.stream()
                .map(BodyPhotoView::occurredOn)
                .max(LocalDate::compareTo)
                .orElseThrow();
        List<NearbyMeasurement> readings = new ArrayList<>();
        LocalDate from = first.minusDays(days);
        LocalDate to = last.plusDays(days);
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(366)) {
            LocalDate end = start.plusDays(365).isAfter(to) ? to : start.plusDays(365);
            for (EntriesApi.Entry e : entries.entriesBound(userId, start, end, Set.of(EntryKind.MEASUREMENT), false)) {
                EntriesApi.MeasurementView m = e.measurement();
                // An estimate worked out across a gap isn't a measurement.
                if (m != null && m.value() != null && e.source() != EntrySource.ESTIMATE) {
                    readings.add(
                            new NearbyMeasurement(m.typeKey(), m.value(), m.unit(), e.occurredOn(), 0, e.source()));
                }
            }
        }
        for (BodyPhotoView v : views) {
            Map<String, NearbyMeasurement> nearest = new java.util.TreeMap<>();
            for (NearbyMeasurement r : readings) {
                long away = Math.abs(ChronoUnit.DAYS.between(v.occurredOn(), r.on()));
                NearbyMeasurement held = nearest.get(r.type());
                // Nearest first; on the same day apart, what was logged or imported wins over a device
                // reading (Simon: the sheet wins over Health Connect on weight and waist).
                boolean better = held == null
                        || away < held.daysAway()
                        || (away == held.daysAway()
                                && held.source().isDevice()
                                && !r.source().isDevice());
                if (away <= days && better) {
                    nearest.put(
                            r.type(), new NearbyMeasurement(r.type(), r.value(), r.unit(), r.on(), away, r.source()));
                }
            }
            out.put(v.id(), List.copyOf(nearest.values()));
        }
        return out;
    }

    /** Whether the coach may see processed images ({@code bodyPhotos.coachCanSee}). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean coachCanSee(UUID userId) {
        return settings.value(userId, "bodyPhotos.coachCanSee").asBoolean(true)
                && consents.isCurrent(userId, ConsentKind.BODY_PHOTOS);
    }

    /** The pose of a photo the user can see, for the coach's tool. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public BodyPose poseBound(UUID userId, UUID id) {
        return load(userId, id).getPose();
    }

    // --- For the fat and muscle analysis (FR-PHOTO-12), bound to the user ---

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyPhoto loadBound(UUID userId, UUID id) {
        return load(userId, id);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyFigures figuresBound(UUID userId, BodyPhoto photo) {
        return figures(userId, photo);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyPhotoView viewBound(UUID userId, BodyPhoto photo) {
        return view(userId, photo);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    void requireConsentsBound(UUID userId) {
        requireConsents(userId);
    }

    // --- Views ---

    /** What a view needs from outside the photo: everything for comparisons and centimetres. */
    private record Context(
            List<BodyPhoto> live,
            Map<UUID, BodyFigures> figures,
            List<BodyPhotoMeasures.Tape> tapes,
            Double heightCm,
            int calibrationDays,
            ZoneId zone) {}

    private Context context(UUID userId) {
        List<BodyPhoto> live =
                photos.findLive(userId).stream().filter(p -> !p.isPurged()).toList();
        Map<UUID, BodyFigures> figures = new HashMap<>();
        for (BodyPhoto p : live) {
            figures.put(p.getId(), figures(userId, p));
        }
        List<BodyPhotoMeasures.Tape> tapes = new ArrayList<>();
        if (!live.isEmpty()) {
            int days = settings.value(userId, "bodyPhotos.calibrationDays").asInt(3);
            LocalDate from = live.getFirst().getOccurredOn().minusDays(days);
            LocalDate to = live.getLast().getOccurredOn().plusDays(days);
            for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(366)) {
                LocalDate end = start.plusDays(365).isAfter(to) ? to : start.plusDays(365);
                for (EntriesApi.Entry e :
                        entries.entriesBound(userId, start, end, Set.of(EntryKind.MEASUREMENT), false)) {
                    EntriesApi.MeasurementView m = e.measurement();
                    if (m != null && BodyPhotoMeasures.SITES.containsValue(m.typeKey())) {
                        BodyPhotoMeasures.toCm(m.value(), m.unit())
                                .ifPresent(
                                        cm -> tapes.add(new BodyPhotoMeasures.Tape(m.typeKey(), e.occurredOn(), cm)));
                    }
                }
            }
        }
        AppUser user = users.findById(userId).orElseThrow();
        return new Context(
                live,
                figures,
                tapes,
                user.getHeightCm(sealed) == null
                        ? null
                        : user.getHeightCm(sealed).doubleValue(),
                settings.value(userId, "bodyPhotos.calibrationDays").asInt(3),
                ZoneId.of(user.getTimezone()));
    }

    private BodyPhotoView view(UUID userId, BodyPhoto photo) {
        return view(context(userId), photo);
    }

    private BodyPhotoView view(Context context, BodyPhoto photo) {
        BodyFigures mine = photo.isPurged()
                ? null
                : context.figures().computeIfAbsent(photo.getId(), id -> figures(photo.getUserId(), photo));
        BodyPhoto previous = photo.isPurged() ? null : previousIn(context.live(), photo);
        List<BodyPhotoChange> changes = previous == null || mine == null
                ? List.of()
                : BodyPhotoMeasures.changes(context.figures().get(previous.getId()), mine);
        List<BodyPhotosApi.BodyPhotoCircumference> circumferences = List.of();
        if (mine != null && !photo.isDeleted()) {
            List<BodyPhotoMeasures.Pair> pairs = pairs(context);
            circumferences = pairs.stream()
                    .filter(p -> p.on().equals(photo.getOccurredOn()))
                    .findFirst()
                    .map(p -> BodyPhotoMeasures.circumferences(
                            p, pairs, context.tapes(), context.heightCm(), context.calibrationDays()))
                    .orElse(List.of());
        }
        return new BodyPhotoView(
                photo.getId(),
                photo.getOccurredOn(),
                localTime(photo.getOccurredAt(), context.zone()),
                photo.getPose(),
                photo.getNote(),
                photo.isDeleted(),
                photo.isPurged(),
                photo.getCreatedAt(),
                mine == null ? List.of() : levels(mine),
                mine == null ? null : frame(mine),
                previous == null ? null : previous.getId(),
                changes,
                circumferences);
    }

    /** Each day with a front (or back) and a side photo, oldest first; the day's latest of each. */
    private static List<BodyPhotoMeasures.Pair> pairs(Context context) {
        Map<LocalDate, BodyFigures> facing = new LinkedHashMap<>();
        Map<LocalDate, BodyFigures> side = new LinkedHashMap<>();
        for (BodyPhoto p : context.live()) {
            BodyFigures f = context.figures().get(p.getId());
            if (f == null) {
                continue;
            }
            if (p.getPose() == BodyPose.SIDE) {
                side.put(p.getOccurredOn(), f);
            } else if (p.getPose() == BodyPose.FRONT || !facing.containsKey(p.getOccurredOn())) {
                facing.put(p.getOccurredOn(), f);
            }
        }
        List<BodyPhotoMeasures.Pair> pairs = new ArrayList<>();
        for (Map.Entry<LocalDate, BodyFigures> e : facing.entrySet()) {
            BodyFigures s = side.get(e.getKey());
            if (s != null) {
                pairs.add(new BodyPhotoMeasures.Pair(e.getKey(), e.getValue(), s));
            }
        }
        pairs.sort(Comparator.comparing(BodyPhotoMeasures.Pair::on));
        return pairs;
    }

    /** The live photo of the same pose just before this one. */
    private static BodyPhoto previousIn(List<BodyPhoto> live, BodyPhoto photo) {
        BodyPhoto previous = null;
        for (BodyPhoto p : live) {
            if (Objects.equals(p.getId(), photo.getId())) {
                break;
            }
            if (p.getPose() == photo.getPose() && !p.getOccurredOn().isAfter(photo.getOccurredOn())) {
                previous = p;
            }
        }
        return previous;
    }

    private Optional<BodyPhoto> latestBefore(UUID userId, BodyPose pose, LocalDate day, UUID except) {
        BodyPhoto found = null;
        for (BodyPhoto p : photos.findLive(userId)) {
            if (p.isPurged() || p.getPose() != pose || Objects.equals(p.getId(), except)) {
                continue;
            }
            if (day == null || !p.getOccurredOn().isAfter(day)) {
                found = p;
            }
        }
        return Optional.ofNullable(found);
    }

    private BodyFigures figures(UUID userId, BodyPhoto photo) {
        if (photo.getFigures() == null) {
            return null;
        }
        return json.readValue(cipher.decrypt(userId, FIGURES_FIELD, photo.getFigures()), BodyFigures.class);
    }

    static List<BodyPhotoLevel> levels(BodyFigures figures) {
        List<BodyPhotoLevel> out = new ArrayList<>();
        for (String name : BodyFigures.Level.NAMES) {
            BodyFigures.Level l = figures.levels().get(name);
            if (l != null) {
                out.add(new BodyPhotoLevel(name, l.ratio(), l.plusMinus(), l.excluded()));
            }
        }
        return out;
    }

    static BodyPhotoFrame frame(BodyFigures figures) {
        BodyFigures.Frame f = figures.frame();
        return new BodyPhotoFrame(
                f.sourceWidth(), f.sourceHeight(), f.width(), f.height(), f.a(), f.b(), f.c(), f.d(), f.e(), f.f());
    }

    // --- Helpers ---

    private BodyPhoto load(UUID userId, UUID id) {
        return photos.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such body photo."));
    }

    private void requireConsents(UUID userId) {
        requireHealthDataConsent(userId);
        if (!consents.isCurrent(userId, ConsentKind.BODY_PHOTOS)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to body photos first.");
        }
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    private static void checkDate(LocalDate day, LocalDate today) {
        if (day.isAfter(today.plusDays(1))) {
            throw Problems.badRequest("A body photo can't be dated in the future.");
        }
        if (day.isBefore(LocalDate.of(1900, 1, 1))) {
            throw Problems.badRequest("That date is too far back.");
        }
    }

    private ZoneId zone(UUID userId) {
        return ZoneId.of(users.findById(userId).orElseThrow().getTimezone());
    }

    private int undoSeconds(UUID userId) {
        return settings.value(userId, "undo.seconds").asInt();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant at(LocalDate day, LocalTime time, ZoneId zone) {
        return time == null ? null : day.atTime(time).atZone(zone).toInstant();
    }

    private static LocalTime localTime(Instant at, ZoneId zone) {
        return at == null ? null : at.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    static String label(BodyPose pose) {
        return pose.name().toLowerCase(java.util.Locale.ROOT);
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    /** For the history: a photo's state as JSON. */
    JsonNode state(BodyPhoto photo) {
        return json.valueToTree(photo.state());
    }
}
