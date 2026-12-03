package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotoAnalyst.Reading;
import app.relentless.bodyphoto.BodyPhotoService.NearbyMeasurement;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoAnalysis;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoAnalysisResult;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoBodyFat;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoComposition;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoRegion;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.logging.EntryService;
import app.relentless.privacy.AuditActor;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The fat and muscle analysis of body photos (FR-PHOTO-12). Claude reads two processed photos of the
 * same pose (or one on its own); this caps its confidence by the photos' quality, works out fat and
 * lean kilograms from the body-fat ranges and the nearby weights, and keeps the reading so each
 * comparison is paid for once.
 */
@Service
public class BodyPhotoAnalysisService {

    static final String READING_FIELD = "body_photo_analysis.reading";

    /** No reading is ever surer than this: a photo is a photo, not a scan. */
    static final double MAX_CONFIDENCE = 0.9;

    /** The least the cap goes to, so a poor photo still says something. */
    static final double MIN_CAP = 0.2;

    /** Taken off the cap when the head or feet were out of frame. */
    static final double PARTLY_IN_FRAME_PENALTY = 0.15;

    /** A pose confidence below this is called half turned. */
    static final double POSE_SURE = 0.9;

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoAnalysisService.class);

    private final BodyPhotoService photos;
    private final BodyPhotoAnalyst analyst;
    private final KeptBodyPhotoAnalysisRepository kept;
    private final FieldCipher cipher;
    private final RowLevelSecurity rowLevelSecurity;
    private final AppUserRepository users;
    private final SealedValues sealed;
    private final EntryService entries;
    private final JsonMapper json;
    private final TransactionTemplate transactions;

    BodyPhotoAnalysisService(
            BodyPhotoService photos,
            BodyPhotoAnalyst analyst,
            KeptBodyPhotoAnalysisRepository kept,
            FieldCipher cipher,
            RowLevelSecurity rowLevelSecurity,
            AppUserRepository users,
            SealedValues sealed,
            EntryService entries,
            JsonMapper json,
            PlatformTransactionManager transactionManager) {
        this.photos = photos;
        this.analyst = analyst;
        this.kept = kept;
        this.cipher = cipher;
        this.rowLevelSecurity = rowLevelSecurity;
        this.users = users;
        this.sealed = sealed;
        this.entries = entries;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * The analysis of a photo against another of the same pose, or on its own: the kept one when
     * nothing it read has changed, otherwise a new one.
     *
     * @param runNew false to only read a kept analysis (status FAILED when there's none)
     */
    public BodyPhotoAnalysisResult analyse(UUID userId, UUID photoId, @Nullable UUID otherId, boolean runNew) {
        Prepared prepared = bound(userId, () -> prepare(userId, photoId, otherId));
        UUID laterId = prepared.later().id();
        BodyPhotoView earlierView = prepared.earlier();
        UUID earlierId = earlierView == null ? null : earlierView.id();
        if (prepared.kept().isPresent()) {
            return ready(prepared, prepared.kept().get(), true);
        }
        if (!runNew) {
            return new BodyPhotoAnalysisResult(BodyPhotoAnalyst.Status.FAILED.name(), laterId, earlierId, null);
        }
        BodyPhotoAnalyst.Status available = analyst.available(userId);
        if (available != BodyPhotoAnalyst.Status.READY) {
            return new BodyPhotoAnalysisResult(available.name(), laterId, earlierId, null);
        }
        // Only now are the images decrypted, and each read is audited as the system's.
        BodyPhotoAnalyst.Input input = bound(userId, () -> input(userId, prepared));
        BodyPhotoAnalyst.Outcome outcome = analyst.read(userId, input);
        if (outcome.status() != BodyPhotoAnalyst.Status.READY || outcome.reading() == null) {
            return new BodyPhotoAnalysisResult(outcome.status().name(), laterId, earlierId, null);
        }
        Stored stored = new Stored(outcome.reading(), Instant.now());
        try {
            bound(userId, () -> {
                String sealed = cipher.encrypt(userId, READING_FIELD, json.writeValueAsString(stored));
                Optional<KeptBodyPhotoAnalysis> held = kept.findPair(userId, laterId, earlierId);
                if (held.isPresent()) {
                    held.get().replace(prepared.fingerprint(), sealed, outcome.model());
                } else {
                    kept.saveAndFlush(new KeptBodyPhotoAnalysis(
                            UUID.randomUUID(),
                            userId,
                            laterId,
                            earlierId,
                            prepared.fingerprint(),
                            sealed,
                            outcome.model()));
                }
                return null;
            });
        } catch (DataIntegrityViolationException e) {
            // Two requests for the same pair at once: the other one's is kept, and this one's is shown.
            log.info("Body photo analysis already kept by a request at the same time");
        }
        log.info(
                "Body photo analysis made, pose {}",
                BodyPhotoService.label(prepared.later().pose()));
        return ready(prepared, stored, false);
    }

    /**
     * For the coach's {@code get_body_photos}: each photo's kept analysis against the photo before it
     * (its {@code comparedWith}), when one is kept and nothing it read has changed. Never runs one.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<UUID, BodyPhotoAnalysis> keptBound(
            UUID userId, List<BodyPhotoView> views, Map<UUID, List<NearbyMeasurement>> nearby) {
        Map<UUID, BodyPhotoAnalysis> out = new LinkedHashMap<>();
        Map<UUID, BodyPhotoView> byId = new LinkedHashMap<>();
        for (BodyPhotoView v : views) {
            byId.put(v.id(), v);
        }
        for (BodyPhotoView v : views) {
            if (v.purged() || v.deleted()) {
                continue;
            }
            Optional<KeptBodyPhotoAnalysis> held = kept.findPair(userId, v.id(), v.comparedWith());
            if (held.isEmpty()) {
                continue;
            }
            BodyPhotoView earlier = v.comparedWith() == null ? null : byId.get(v.comparedWith());
            if (v.comparedWith() != null && earlier == null) {
                // The earlier photo is outside the window asked for: load it to check the fingerprint.
                BodyPhoto p = photos.loadBound(userId, v.comparedWith());
                if (p.isPurged()) {
                    continue;
                }
                earlier = photos.viewBound(userId, p);
            }
            List<NearbyMeasurement> earlierNearby = earlier == null
                    ? List.of()
                    : nearby.containsKey(earlier.id())
                            ? nearby.get(earlier.id())
                            : photos.nearbyBound(userId, List.of(earlier)).getOrDefault(earlier.id(), List.of());
            Prepared prepared = new Prepared(
                    earlier,
                    v,
                    earlier == null ? null : photos.figuresBound(userId, photos.loadBound(userId, earlier.id())),
                    photos.figuresBound(userId, photos.loadBound(userId, v.id())),
                    earlierNearby,
                    nearby.getOrDefault(v.id(), List.of()),
                    null,
                    Optional.empty());
            String fingerprint = fingerprint(prepared, heightCm(userId));
            if (!held.get().getFingerprint().equals(fingerprint)) {
                continue;
            }
            Stored stored = open(userId, held.get());
            out.put(v.id(), analysis(prepared, stored, true));
        }
        return out;
    }

    /** Every kept analysis, for the data export (FR-DATA-01). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<Map<String, Object>> exportBound(UUID userId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (KeptBodyPhotoAnalysis a : kept.findByUserId(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("photoId", a.getPhotoId());
            row.put("comparedWith", a.getEarlierId());
            row.put("model", a.getModel());
            row.put("reading", open(userId, a));
            out.add(row);
        }
        return out;
    }

    // --- Working it out ---

    /** What a reading is kept as: Claude's reading, cleaned, and when it was made. */
    record Stored(Reading reading, Instant at) {}

    /** Both photos, in order, with what the reading depends on. */
    private record Prepared(
            @Nullable BodyPhotoView earlier,
            BodyPhotoView later,
            @Nullable BodyFigures earlierFigures,
            BodyFigures laterFigures,
            List<NearbyMeasurement> earlierNearby,
            List<NearbyMeasurement> laterNearby,
            @Nullable String fingerprint,
            Optional<Stored> kept) {}

    private Prepared prepare(UUID userId, UUID photoId, @Nullable UUID otherId) {
        photos.requireConsentsBound(userId);
        BodyPhoto first = photos.loadBound(userId, photoId);
        BodyPhoto second = otherId == null || otherId.equals(photoId) ? null : photos.loadBound(userId, otherId);
        if (first.isPurged() || (second != null && second.isPurged())) {
            throw Problems.of(HttpStatus.GONE, "That photo was erased for good.");
        }
        if (second != null && first.getPose() != second.getPose()) {
            throw Problems.badRequest("Compare two photos of the same pose.");
        }
        BodyPhoto later = first;
        BodyPhoto earlier = second;
        if (second != null) {
            Comparator<BodyPhoto> order = Comparator.comparing(BodyPhoto::getOccurredOn)
                    .thenComparing(BodyPhoto::getOccurredAt, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(BodyPhoto::getCreatedAt);
            if (order.compare(first, second) < 0) {
                later = second;
                earlier = first;
            }
        }
        BodyPhotoView laterView = photos.viewBound(userId, later);
        BodyPhotoView earlierView = earlier == null ? null : photos.viewBound(userId, earlier);
        List<BodyPhotoView> both = earlierView == null ? List.of(laterView) : List.of(earlierView, laterView);
        Map<UUID, List<NearbyMeasurement>> nearby = photos.nearbyBound(userId, both);
        Prepared prepared = new Prepared(
                earlierView,
                laterView,
                earlier == null ? null : photos.figuresBound(userId, earlier),
                photos.figuresBound(userId, later),
                earlierView == null ? List.of() : nearby.getOrDefault(earlierView.id(), List.of()),
                nearby.getOrDefault(laterView.id(), List.of()),
                null,
                Optional.empty());
        String fingerprint = fingerprint(prepared, heightCm(userId));
        Optional<Stored> stored = kept.findPair(userId, later.getId(), earlier == null ? null : earlier.getId())
                .filter(k -> k.getFingerprint().equals(fingerprint))
                .map(k -> open(userId, k));
        return new Prepared(
                prepared.earlier(),
                prepared.later(),
                prepared.earlierFigures(),
                prepared.laterFigures(),
                prepared.earlierNearby(),
                prepared.laterNearby(),
                fingerprint,
                stored);
    }

    private BodyPhotoAnalyst.Input input(UUID userId, Prepared p) {
        AppUser user = users.findById(userId).orElseThrow();
        Integer age = user.getDob(sealed) == null
                ? null
                : Period.between(user.getDob(sealed), entries.currentDay(userId))
                        .getYears();
        BodyPhotoAnalyst.Photo later = new BodyPhotoAnalyst.Photo(
                p.later().occurredOn(),
                photos.imageBound(userId, p.later().id(), AuditActor.SYSTEM),
                p.laterFigures(),
                p.laterNearby());
        BodyPhotoView earlierView = p.earlier();
        BodyPhotoAnalyst.Photo earlier = earlierView == null
                ? null
                : new BodyPhotoAnalyst.Photo(
                        earlierView.occurredOn(),
                        photos.imageBound(userId, earlierView.id(), AuditActor.SYSTEM),
                        p.earlierFigures(),
                        p.earlierNearby());
        BodyFigures earlierFigures = p.earlierFigures();
        List<BodyPhotosApi.BodyPhotoChange> changes =
                earlierFigures == null ? List.of() : BodyPhotoMeasures.changes(earlierFigures, p.laterFigures());
        return new BodyPhotoAnalyst.Input(
                p.later().pose(),
                earlier,
                later,
                changes,
                user.getSex(sealed) == null ? null : user.getSex(sealed).name(),
                age,
                user.getHeightCm(sealed) == null
                        ? null
                        : user.getHeightCm(sealed).doubleValue());
    }

    private Double heightCm(UUID userId) {
        AppUser user = users.findById(userId).orElseThrow();
        return user.getHeightCm(sealed) == null
                ? null
                : user.getHeightCm(sealed).doubleValue();
    }

    private BodyPhotoAnalysisResult ready(Prepared p, Stored stored, boolean reused) {
        BodyPhotoView earlier = p.earlier();
        return new BodyPhotoAnalysisResult(
                BodyPhotoAnalyst.Status.READY.name(),
                p.later().id(),
                earlier == null ? null : earlier.id(),
                analysis(p, stored, reused));
    }

    private Stored open(UUID userId, KeptBodyPhotoAnalysis k) {
        return json.readValue(cipher.decrypt(userId, READING_FIELD, k.getReading()), Stored.class);
    }

    private static BodyPhotoAnalysis analysis(Prepared p, Stored stored, boolean reused) {
        Reading r = stored.reading();
        BodyPhotoView earlierView = p.earlier();
        boolean pair = earlierView != null;
        double cap = cap(p.earlierFigures(), p.laterFigures());
        List<BodyPhotoRegion> regions = r.regions().stream()
                .map(g -> new BodyPhotoRegion(
                        g.region(),
                        g.visible(),
                        g.fat(),
                        g.muscle(),
                        g.definition(),
                        BodyPhotoAnalyst.round2(Math.min(g.confidence(), cap)),
                        g.note()))
                .toList();
        BodyPhotoBodyFat later = bodyFat(r.laterBodyFat(), cap);
        BodyPhotoBodyFat earlier = pair ? bodyFat(r.earlierBodyFat(), cap) : null;
        List<String> limits = new ArrayList<>(photoLimits(p.earlierFigures(), p.laterFigures()));
        for (String l : r.limits()) {
            if (!limits.contains(l)) {
                limits.add(l);
            }
        }
        return new BodyPhotoAnalysis(
                p.later().pose(),
                earlierView != null ? earlierView.occurredOn() : null,
                p.later().occurredOn(),
                earlierView != null
                        ? (int) ChronoUnit.DAYS.between(
                                earlierView.occurredOn(), p.later().occurredOn())
                        : null,
                regions,
                earlier,
                later,
                r.verdict(),
                pair ? BodyPhotoAnalyst.round2(Math.min(r.verdictConfidence(), cap)) : 0,
                r.summary(),
                pair ? composition(earlier, later, weightKg(p.earlierNearby()), weightKg(p.laterNearby())) : null,
                BodyPhotoAnalyst.round2(cap),
                List.copyOf(limits),
                stored.at(),
                reused);
    }

    private static BodyPhotoBodyFat bodyFat(BodyPhotoAnalyst.BodyFat f, double cap) {
        return f == null
                ? null
                : new BodyPhotoBodyFat(f.low(), f.high(), BodyPhotoAnalyst.round2(Math.min(f.confidence(), cap)));
    }

    /**
     * The most confidence the photos allow (Simon's rule: best effort, lower confidence for poorer
     * photos): the weaker photo's pose confidence, less {@link #PARTLY_IN_FRAME_PENALTY} when its head
     * or feet were out of frame, never above {@link #MAX_CONFIDENCE} nor below {@link #MIN_CAP}.
     */
    static double cap(@Nullable BodyFigures earlier, BodyFigures later) {
        double cap = Math.min(MAX_CONFIDENCE, quality(later));
        if (earlier != null) {
            cap = Math.min(cap, quality(earlier));
        }
        return Math.max(MIN_CAP, cap);
    }

    private static double quality(BodyFigures f) {
        Double pose = f.poseConfidence();
        double q = pose == null ? 1 : pose;
        if (Boolean.TRUE.equals(f.heightEstimated())) {
            q -= PARTLY_IN_FRAME_PENALTY;
        }
        return q;
    }

    static List<String> photoLimits(@Nullable BodyFigures earlier, BodyFigures later) {
        List<String> out = new ArrayList<>();
        for (BodyFigures f : earlier == null ? List.of(later) : List.of(earlier, later)) {
            Double pose = f.poseConfidence();
            if (pose != null && pose < POSE_SURE && !out.contains("POSE")) {
                out.add("POSE");
            }
            if (Boolean.TRUE.equals(f.heightEstimated()) && !out.contains("PARTLY_IN_FRAME")) {
                out.add("PARTLY_IN_FRAME");
            }
        }
        return out;
    }

    /**
     * Fat and lean change from the body-fat ranges' middles and the two weights. The ± is the weight
     * times half the ranges' average width: the two readings come from one look at both photos, so
     * their errors are taken as shared rather than added.
     */
    static BodyPhotoComposition composition(
            @Nullable BodyPhotoBodyFat earlier,
            @Nullable BodyPhotoBodyFat later,
            @Nullable Double earlierKg,
            @Nullable Double laterKg) {
        if (earlier == null || later == null || earlierKg == null || laterKg == null) {
            return null;
        }
        double fatBefore = earlierKg * (earlier.low() + earlier.high()) / 200;
        double fatAfter = laterKg * (later.low() + later.high()) / 200;
        double weightChange = laterKg - earlierKg;
        double fatChange = fatAfter - fatBefore;
        double halfWidth = ((earlier.high() - earlier.low()) + (later.high() - later.low())) / 4;
        double plusMinus = (earlierKg + laterKg) / 2 * halfWidth / 100;
        return new BodyPhotoComposition(
                BodyPhotoAnalyst.round1(earlierKg),
                BodyPhotoAnalyst.round1(laterKg),
                BodyPhotoAnalyst.round1(weightChange),
                BodyPhotoAnalyst.round1(fatChange),
                BodyPhotoAnalyst.round1(weightChange - fatChange),
                BodyPhotoAnalyst.round1(plusMinus));
    }

    /** The weight logged nearest a photo, in kg; null when there's none within the calibration days. */
    static Double weightKg(List<NearbyMeasurement> nearby) {
        for (NearbyMeasurement m : nearby) {
            if ("weight".equals(m.type())) {
                return toKg(m.value(), m.unit());
            }
        }
        return null;
    }

    static Double toKg(BigDecimal value, @Nullable String unit) {
        if (value == null) {
            return null;
        }
        double v = value.doubleValue();
        String u = unit == null ? "kg" : unit.trim().toLowerCase(Locale.ROOT);
        return switch (u) {
            case "kg", "kgs" -> v;
            case "lb", "lbs" -> v * 0.45359237;
            case "st" -> v * 6.35029318;
            case "g" -> v / 1000;
            default -> null;
        };
    }

    /**
     * A hash of what a reading depends on: the method's version, the pose, both photos and their days,
     * the measurements near each, and the height. A different hash means it's read again.
     */
    static String fingerprint(Prepared p, @Nullable Double heightCm) {
        StringBuilder s = new StringBuilder();
        s.append("v")
                .append(BodyPhotoAnalyst.VERSION)
                .append('|')
                .append(p.later().pose())
                .append('|');
        BodyPhotoView earlier = p.earlier();
        if (earlier != null) {
            s.append(earlier.id()).append('@').append(earlier.occurredOn());
            nearby(s, p.earlierNearby());
        }
        s.append('|').append(p.later().id()).append('@').append(p.later().occurredOn());
        nearby(s, p.laterNearby());
        s.append('|').append(heightCm == null ? "-" : String.format(Locale.ROOT, "%.0f", heightCm));
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256").digest(s.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void nearby(StringBuilder s, List<NearbyMeasurement> nearby) {
        nearby.stream()
                .sorted(Comparator.comparing(NearbyMeasurement::type))
                .forEach(m -> s.append(';')
                        .append(m.type())
                        .append('=')
                        .append(m.value().stripTrailingZeros().toPlainString())
                        .append(m.unit())
                        .append('@')
                        .append(m.on()));
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
