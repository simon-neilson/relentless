package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChange;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoFrame;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoLevel;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoView;
import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.web.Problems;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * How body photos look to the app (FR-PHOTO-07): each photo's levels, frame, changes since the last
 * of its pose, and circumferences worked out with tape measurements near its day. Loads photos and
 * reads their figures.
 */
@Component
class BodyPhotoViews {

    /** How many of the person's latest whole-body photos give their own torso share. */
    static final int OWN_TORSO_PHOTOS = 5;

    private final BodyPhotoRepository photos;
    private final FieldCipher cipher;
    private final AppUserRepository users;
    private final SealedValues sealed;
    private final SettingsService settings;
    private final EntryService entries;
    private final JsonMapper json;

    BodyPhotoViews(
            BodyPhotoRepository photos,
            FieldCipher cipher,
            AppUserRepository users,
            SealedValues sealed,
            SettingsService settings,
            EntryService entries,
            JsonMapper json) {
        this.photos = photos;
        this.cipher = cipher;
        this.users = users;
        this.sealed = sealed;
        this.settings = settings;
        this.entries = entries;
        this.json = json;
    }

    /** What a view needs from outside the photo: everything for comparisons and centimetres. */
    record Context(
            List<BodyPhoto> live,
            Map<UUID, BodyFigures> figures,
            List<BodyPhotoMeasures.Tape> tapes,
            Double heightCm,
            int calibrationDays,
            ZoneId zone) {}

    Context context(UUID userId) {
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

    BodyPhotoView view(UUID userId, BodyPhoto photo) {
        return view(context(userId), photo);
    }

    BodyPhotoView view(Context context, BodyPhoto photo) {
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
                BodyPhotoBasics.localTime(photo.getOccurredAt(), context.zone()),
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

    Optional<BodyPhoto> latestBefore(UUID userId, BodyPose pose, LocalDate day, UUID except) {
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

    BodyFigures figures(UUID userId, BodyPhoto photo) {
        if (photo.getFigures() == null) {
            return null;
        }
        return json.readValue(
                cipher.decrypt(userId, BodyPhotoService.FIGURES_FIELD, photo.getFigures()), BodyFigures.class);
    }

    /** Figures held encrypted for a photo waiting for Save. */
    BodyFigures heldFigures(UUID userId, String encrypted) {
        return json.readValue(cipher.decrypt(userId, BodyPhotoService.FIGURES_FIELD, encrypted), BodyFigures.class);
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

    BodyPhoto load(UUID userId, UUID id) {
        return photos.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such body photo."));
    }

    /**
     * The person's own shoulders-to-hips share of their height: the median over their latest
     * whole-body photos, the ruler for a photo with the head or feet out of frame. Null when they
     * have none yet.
     */
    Double ownTorsoShare(UUID userId) {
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

    /** The person's height in millimetres, or null when it isn't known. */
    Double heightMm(UUID userId) {
        AppUser user = users.findById(userId).orElseThrow();
        return user.getHeightCm(sealed) == null
                ? null
                : user.getHeightCm(sealed).doubleValue() * 10;
    }

    /** For the history: a photo's state as JSON. */
    JsonNode state(BodyPhoto photo) {
        return json.valueToTree(photo.state());
    }
}
