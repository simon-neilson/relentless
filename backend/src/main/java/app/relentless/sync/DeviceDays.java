package app.relentless.sync;

import app.relentless.sync.seams.ActiveKcalMethod;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each hub's totals for a day, and the day's one device entry they share (FR-DEV-12).
 *
 * <p>A day's daily totals have the same external ids in every hub ({@code steps:2026-12-03}), each
 * hub's under its own source, and all point at the same activity entry. Each hub's own figures are
 * kept in {@code device_day_hub}; a day synced before there were two hubs has no row there, so its
 * figures are read back from the versions its refs keep.
 */
@Component
class DeviceDays {

    /** The daily-total keys of {@code health-connect-types.yml}, as external ids are built from them. */
    static final List<String> KEYS = List.of("steps", "totalCalories", "activeCalories", "distance", "floors");

    private static final TypeReference<List<Integer>> HOURS = new TypeReference<>() {};

    private final DeviceDayHubRepository hubDays;
    private final ExternalRefRepository refs;
    private final StepsByHourRepository stepsByHour;
    private final JsonMapper json;

    DeviceDays(
            DeviceDayHubRepository hubDays,
            ExternalRefRepository refs,
            StepsByHourRepository stepsByHour,
            JsonMapper json) {
        this.hubDays = hubDays;
        this.refs = refs;
        this.stepsByHour = stepsByHour;
        this.json = json;
    }

    static List<String> externalIds(LocalDate date) {
        return KEYS.stream().map(key -> externalId(key, date)).toList();
    }

    static String externalId(String key, LocalDate date) {
        return key + ":" + date;
    }

    /** The date of a daily total's external id, {@code steps:2026-12-03}. */
    static LocalDate dateOf(String externalId) {
        return LocalDate.parse(externalId.substring(externalId.indexOf(':') + 1));
    }

    /** The day's refs from every hub, by hub, each by its key. */
    Map<Hub, Map<String, ExternalRef>> refs(UUID userId, LocalDate date) {
        Map<Hub, Map<String, ExternalRef>> byHub = new EnumMap<>(Hub.class);
        for (ExternalRef ref : refs.findByUserIdAndExternalIdIn(userId, externalIds(date))) {
            Hub.ofId(ref.getSource())
                    .ifPresent(hub -> byHub.computeIfAbsent(hub, h -> new java.util.LinkedHashMap<>())
                            .put(ref.getRecordType(), ref));
        }
        return byHub;
    }

    /** The day's device entry, whichever hub made it. */
    static Optional<UUID> entryId(Map<Hub, Map<String, ExternalRef>> refsByHub) {
        return refsByHub.values().stream()
                .flatMap(byKey -> byKey.values().stream())
                .map(ExternalRef::getEntityId)
                .findFirst();
    }

    /** Keeps a hub's figures for the day, or forgets them when it has none. */
    void store(UUID userId, Hub hub, LocalDate date, @Nullable HubDay day) {
        Optional<DeviceDayHub> stored = hubDays.findByUserIdAndHubAndDate(userId, hub.id(), date);
        if (day == null || day.isEmpty()) {
            stored.ifPresent(hubDays::delete);
            return;
        }
        DeviceDayHub row = stored.orElseGet(() -> new DeviceDayHub(userId, hub, date));
        row.setTotals(json.writeValueAsString(day));
        hubDays.save(row);
    }

    /** Each other hub's figures for the day, leaving out {@code except}. */
    List<HubDay> others(UUID userId, LocalDate date, Hub except, Map<Hub, Map<String, ExternalRef>> refsByHub) {
        Map<Hub, HubDay> byHub = new EnumMap<>(Hub.class);
        for (DeviceDayHub row : hubDays.findByUserIdAndDate(userId, date)) {
            Hub.ofId(row.getHub()).ifPresent(hub -> byHub.put(hub, json.readValue(row.getTotals(), HubDay.class)));
        }
        List<HubDay> others = new ArrayList<>();
        for (Hub hub : Hub.values()) {
            if (hub == except) {
                continue;
            }
            HubDay day = byHub.get(hub);
            if (day == null && refsByHub.containsKey(hub)) {
                day = fromRefs(userId, date, refsByHub.get(hub));
            }
            if (day != null && !day.isEmpty()) {
                others.add(day);
            }
        }
        return others;
    }

    /**
     * A hub's day as its refs' versions keep it, for days synced before each hub's figures were kept.
     * Only Health Connect had days then, and its hours are the day's.
     */
    private HubDay fromRefs(UUID userId, LocalDate date, Map<String, ExternalRef> byKey) {
        Integer steps = Optional.ofNullable(byKey.get("steps"))
                .map(ref -> Integer.valueOf(ref.getVersion()))
                .orElse(null);
        List<Integer> hours = steps == null
                ? null
                : stepsByHour
                        .findByUserIdAndDate(userId, date)
                        .map(row -> json.readValue(row.getHours(), HOURS))
                        .orElse(null);
        Double totalKcal = null;
        Double activeKcal = null;
        ActiveKcalMethod method = ActiveKcalMethod.UNKNOWN;
        ExternalRef total = byKey.get("totalCalories");
        if (total != null) {
            // "total|method|active", as SyncIngestService versions it.
            String[] parts = total.getVersion().split("\\|", -1);
            totalKcal = Double.valueOf(parts[0]);
            method = ActiveKcalMethod.valueOf(parts[1]);
            activeKcal = "null".equals(parts[2]) ? null : Double.valueOf(parts[2]);
        } else if (byKey.containsKey("activeCalories")) {
            ActiveEnergy.Result active = ActiveEnergy.work(
                    Double.valueOf(byKey.get("activeCalories").getVersion()),
                    null,
                    OptionalDouble.empty(),
                    OptionalDouble.empty(),
                    java.time.Duration.ZERO);
            activeKcal = active.kcal();
            method = active.method();
        }
        ExternalRef any = byKey.values().iterator().next();
        return new HubDay(
                steps,
                hours,
                totalKcal,
                activeKcal,
                method,
                Optional.ofNullable(byKey.get("distance"))
                        .map(ref -> Double.valueOf(ref.getVersion()))
                        .orElse(null),
                Optional.ofNullable(byKey.get("floors"))
                        .map(ref -> Double.valueOf(ref.getVersion()))
                        .orElse(null),
                byKey.values().stream()
                        .map(ExternalRef::getRecordEndAt)
                        .max(java.util.Comparator.naturalOrder())
                        .orElse(any.getRecordEndAt()),
                byKey.values().stream()
                        .map(ExternalRef::getDataOrigin)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .collect(Collectors.collectingAndThen(
                                Collectors.joining(","), joined -> joined.isEmpty() ? null : joined)));
    }
}
