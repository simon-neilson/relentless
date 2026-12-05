package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.EntrySource;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.settings.SettingsService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Reads body photos for the app and the coach (FR-PHOTO-07, FR-PHOTO-09): every view of an image is audited. */
@Component
class BodyPhotoReads {

    private final BodyPhotoRepository photos;
    private final BodyPhotoViews views;
    private final AuditService audit;
    private final FieldCipher cipher;
    private final SettingsService settings;
    private final ConsentService consents;
    private final EntryService entries;

    BodyPhotoReads(
            BodyPhotoRepository photos,
            BodyPhotoViews views,
            AuditService audit,
            FieldCipher cipher,
            SettingsService settings,
            ConsentService consents,
            EntryService entries) {
        this.photos = photos;
        this.views = views;
        this.audit = audit;
        this.cipher = cipher;
        this.settings = settings;
        this.consents = consents;
        this.entries = entries;
    }

    BodyPhotosApi.BodyPhotosResponse list(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        LocalDate last = to == null ? from : to;
        // No cap on the span: the photos screen asks for every photo a person has, and there are few.
        if (last.isBefore(from)) {
            throw Problems.badRequest("The range ends before it starts: " + from + " to " + last + ".");
        }
        List<BodyPhotoView> views = inRange(userId, from, last, includeDeleted);
        if (!views.isEmpty()) {
            audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, BodyPhotoService.ENTITY, null);
        }
        return new BodyPhotosApi.BodyPhotosResponse(views);
    }

    BodyPhotoView get(UUID userId, UUID id) {
        BodyPhoto photo = views.load(userId, id);
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, BodyPhotoService.ENTITY, id);
        return views.view(userId, photo);
    }

    byte[] image(UUID userId, UUID id, AuditActor actor) {
        BodyPhoto photo = views.load(userId, id);
        if (photo.isPurged()) {
            throw Problems.of(HttpStatus.GONE, "That photo was erased for good.");
        }
        audit.record(userId, actor, AuditAction.BODY_PHOTO_VIEWED, BodyPhotoService.ENTITY, id);
        return cipher.decryptBytes(userId, BodyPhotoService.IMAGE_FIELD, photo.getImage());
    }

    BodyPhotosApi.BodyPhotoComparison compare(UUID userId, UUID a, UUID b) {
        BodyPhoto first = views.load(userId, a);
        BodyPhoto second = views.load(userId, b);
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
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_READ, BodyPhotoService.ENTITY, null);
        return new BodyPhotosApi.BodyPhotoComparison(
                views.view(userId, earlier),
                views.view(userId, later),
                BodyPhotoMeasures.changes(views.figures(userId, earlier), views.figures(userId, later)));
    }

    /** Views of the photos dated in a range, for callers bound to the user (the coach's tool). */
    List<BodyPhotoView> inRange(UUID userId, LocalDate from, LocalDate to, boolean includeDeleted) {
        BodyPhotoViews.Context context = views.context(userId);
        return photos.findInRange(userId, from, to, includeDeleted).stream()
                .map(p -> views.view(context, p))
                .toList();
    }

    /**
     * For each photo, the nearest measurement of each type (weight, waist and so on) logged within
     * {@code bodyPhotos.calibrationDays} of its day.
     */
    Map<UUID, List<BodyPhotoService.NearbyMeasurement>> nearby(UUID userId, List<BodyPhotoView> views) {
        Map<UUID, List<BodyPhotoService.NearbyMeasurement>> out = new HashMap<>();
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
        List<BodyPhotoService.NearbyMeasurement> readings = new ArrayList<>();
        LocalDate from = first.minusDays(days);
        LocalDate to = last.plusDays(days);
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(366)) {
            LocalDate end = start.plusDays(365).isAfter(to) ? to : start.plusDays(365);
            for (EntriesApi.Entry e : entries.entriesBound(userId, start, end, Set.of(EntryKind.MEASUREMENT), false)) {
                EntriesApi.MeasurementView m = e.measurement();
                // An estimate worked out across a gap isn't a measurement.
                if (m != null && m.value() != null && e.source() != EntrySource.ESTIMATE) {
                    readings.add(new BodyPhotoService.NearbyMeasurement(
                            m.typeKey(), m.value(), m.unit(), e.occurredOn(), 0, e.source()));
                }
            }
        }
        for (BodyPhotoView v : views) {
            Map<String, BodyPhotoService.NearbyMeasurement> nearest = new java.util.TreeMap<>();
            for (BodyPhotoService.NearbyMeasurement r : readings) {
                long away = Math.abs(ChronoUnit.DAYS.between(v.occurredOn(), r.on()));
                BodyPhotoService.NearbyMeasurement held = nearest.get(r.type());
                // Nearest first; on the same day apart, what was logged or imported wins over a device
                // reading (Simon: the sheet wins over Health Connect on weight and waist).
                boolean better = held == null
                        || away < held.daysAway()
                        || (away == held.daysAway()
                                && held.source().isDevice()
                                && !r.source().isDevice());
                if (away <= days && better) {
                    nearest.put(
                            r.type(),
                            new BodyPhotoService.NearbyMeasurement(
                                    r.type(), r.value(), r.unit(), r.on(), away, r.source()));
                }
            }
            out.put(v.id(), List.copyOf(nearest.values()));
        }
        return out;
    }

    /** Whether the coach may see processed images ({@code bodyPhotos.coachCanSee}). */
    boolean coachCanSee(UUID userId) {
        return settings.value(userId, "bodyPhotos.coachCanSee").asBoolean(true)
                && consents.isCurrent(userId, ConsentKind.BODY_PHOTOS);
    }

    /** The pose of a photo the user can see, for the coach's tool. */
    BodyPose pose(UUID userId, UUID id) {
        return views.load(userId, id).getPose();
    }
}
