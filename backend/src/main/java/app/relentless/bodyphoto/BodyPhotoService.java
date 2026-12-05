package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChangeResult;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoConsentView;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPatch;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoPreview;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoSaveRequest;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.logging.EntrySource;
import app.relentless.privacy.AuditActor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Body progress photos (SPEC §4.17): consent, processing in memory, and the Log entry treatment
 * (dated, edited, deleted with undo, restored, erased for good).
 *
 * <p>The original photo lives only in this request's memory: it's decoded, processed and its pixels
 * cleared, never written anywhere or logged. Only the processed image and its figures are kept,
 * encrypted with the user's data key.
 *
 * <p>The work is split by the question each part answers: {@link BodyPhotoConsents}, {@link
 * BodyPhotoPreviews} and {@link GalleryPhotos} (with {@link BodyPhotoEngine} processing), {@link
 * BodyPhotoEntries}, {@link BodyPhotoReads} and {@link BodyPhotoViews}.
 */
@Service
public class BodyPhotoService {

    static final String ENTITY = "body_photo";
    static final String IMAGE_FIELD = "body_photo.image";
    static final String FIGURES_FIELD = "body_photo.figures";

    private final BodyPhotoConsents consents;
    private final BodyPhotoPreviews previews;
    private final GalleryPhotos gallery;
    private final BodyPhotoEntries entries;
    private final BodyPhotoReads reads;
    private final BodyPhotoViews views;
    private final BodyPhotoBasics basics;
    private final RowLevelSecurity rowLevelSecurity;

    BodyPhotoService(
            BodyPhotoConsents consents,
            BodyPhotoPreviews previews,
            GalleryPhotos gallery,
            BodyPhotoEntries entries,
            BodyPhotoReads reads,
            BodyPhotoViews views,
            BodyPhotoBasics basics,
            RowLevelSecurity rowLevelSecurity) {
        this.consents = consents;
        this.previews = previews;
        this.gallery = gallery;
        this.entries = entries;
        this.reads = reads;
        this.views = views;
        this.basics = basics;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    // --- Consent (FR-PHOTO-01) ---

    @Transactional(readOnly = true)
    public BodyPhotoConsentView consent(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return consents.consent(userId);
    }

    @Transactional
    public BodyPhotoConsentView grantConsent(UUID userId, int version) {
        rowLevelSecurity.bindUser(userId);
        return consents.grantConsent(userId, version);
    }

    /** Withdraws the consent and erases every body photo for good. */
    @Transactional
    public BodyPhotoConsentView withdrawConsent(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return consents.withdrawConsent(userId);
    }

    // --- Processing (FR-PHOTO-03 to FR-PHOTO-06) ---

    /**
     * Processes a photo in memory and holds the result for Save. The original is discarded before
     * this returns, whether it worked or not.
     */
    public BodyPhotoPreview process(UUID userId, byte[] bytes, BodyPose chosen) {
        return previews.process(userId, bytes, chosen);
    }

    /**
     * Adds a photo from the gallery in one step (FR-PHOTO-11): finds its pose, processes it as {@link
     * #process} does and saves it straight away, with no preview to confirm. The original is discarded
     * before this returns. The pose is best effort: a half-turned body gets the likelier pose, with a wider ±.
     *
     * @param occurredOn the day it was taken; today when null
     */
    public BodyPhotosApi.BodyPhotoAdded add(UUID userId, byte[] bytes, LocalDate occurredOn, String idempotencyKey) {
        return gallery.add(userId, bytes, occurredOn, idempotencyKey);
    }

    // --- Saving and changing: Log entry treatment (FR-PHOTO-07) ---

    @Transactional
    public BodyPhotoChangeResult save(UUID userId, BodyPhotoSaveRequest request, String idempotencyKey) {
        rowLevelSecurity.bindUser(userId);
        return entries.save(userId, request, idempotencyKey);
    }

    @Transactional
    public BodyPhotoChangeResult update(UUID userId, UUID id, BodyPhotoPatch patch) {
        rowLevelSecurity.bindUser(userId);
        return entries.update(userId, id, patch);
    }

    /** Soft-deletes: Undo and Restore bring it back until it's purged. */
    @Transactional
    public BodyPhotoChangeResult delete(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return entries.setDeleted(userId, id, true);
    }

    @Transactional
    public BodyPhotoChangeResult restore(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return entries.setDeleted(userId, id, false);
    }

    /** Erases the image and figures now (Delete for good). There's no undo. */
    @Transactional
    public BodyPhotoView erase(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return entries.erase(userId, id);
    }

    // --- Reading (FR-PHOTO-07, FR-PHOTO-09) ---

    @Transactional
    public BodyPhotosApi.BodyPhotosResponse list(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        rowLevelSecurity.bindUser(userId);
        return reads.list(userId, from, to, includeDeleted);
    }

    @Transactional
    public BodyPhotoView get(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        return reads.get(userId, id);
    }

    /** The processed image, a PNG. Every view is audited (FR-PHOTO-09). */
    @Transactional
    public byte[] image(UUID userId, UUID id, AuditActor actor) {
        rowLevelSecurity.bindUser(userId);
        return reads.image(userId, id, actor);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public byte[] imageBound(UUID userId, UUID id, AuditActor actor) {
        return reads.image(userId, id, actor);
    }

    @Transactional
    public BodyPhotosApi.BodyPhotoComparison compare(UUID userId, UUID a, UUID b) {
        rowLevelSecurity.bindUser(userId);
        return reads.compare(userId, a, b);
    }

    /** Views of the photos dated in a range, for callers bound to the user (the coach's tool). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<BodyPhotoView> viewsBound(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        return reads.inRange(userId, from, to, includeDeleted);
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
        return reads.nearby(userId, views);
    }

    /** Whether the coach may see processed images ({@code bodyPhotos.coachCanSee}). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean coachCanSee(UUID userId) {
        return reads.coachCanSee(userId);
    }

    /** The pose of a photo the user can see, for the coach's tool. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public BodyPose poseBound(UUID userId, UUID id) {
        return reads.pose(userId, id);
    }

    // --- For the fat and muscle analysis (FR-PHOTO-12), bound to the user ---

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyPhoto loadBound(UUID userId, UUID id) {
        return views.load(userId, id);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyFigures figuresBound(UUID userId, BodyPhoto photo) {
        return views.figures(userId, photo);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BodyPhotoView viewBound(UUID userId, BodyPhoto photo) {
        return views.view(userId, photo);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    void requireConsentsBound(UUID userId) {
        basics.requireConsents(userId);
    }

    static String label(BodyPose pose) {
        return pose.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** For the history: a photo's state as JSON. */
    JsonNode state(BodyPhoto photo) {
        return views.state(photo);
    }
}
