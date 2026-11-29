package app.relentless.logging;

import app.relentless.history.RevisionStore;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** How the history reads and writes food, activity and measurement entries (FR-HIST-01 to FR-HIST-03). */
@Configuration
class EntryRevisionStores {

    @Bean
    RevisionStore foodEntryRevisionStore(FoodEntryRepository foods, JsonMapper json, Clock clock) {
        return new RevisionStore() {
            @Override
            public String entityType() {
                return EntryService.FOOD;
            }

            @Override
            public Optional<JsonNode> current(UUID userId, UUID id) {
                return foods.findByIdAndUserId(id, userId).map(e -> json.valueToTree(e.state()));
            }

            @Override
            public void apply(UUID userId, UUID id, JsonNode state) {
                Optional<FoodEntry> found = foods.findByIdAndUserId(id, userId);
                if (state == null) {
                    found.filter(e -> !e.isDeleted()).ifPresent(e -> e.markDeleted(now(clock)));
                    return;
                }
                FoodEntry.State wanted = json.treeToValue(state, FoodEntry.State.class);
                found.ifPresentOrElse(e -> e.apply(wanted), () -> foods.save(new FoodEntry(id, userId, wanted)));
                foods.flush();
            }

            @Override
            public boolean isDeleted(JsonNode state) {
                return isDeletedState(state);
            }

            @Override
            public Optional<LocalDate> occurredOn(JsonNode state) {
                return day(state);
            }

            @Override
            public String describe(UUID userId, JsonNode state) {
                return state.path("description").asString("Food");
            }
        };
    }

    @Bean
    RevisionStore activityEntryRevisionStore(ActivityEntryRepository activities, JsonMapper json, Clock clock) {
        return new RevisionStore() {
            @Override
            public String entityType() {
                return EntryService.ACTIVITY;
            }

            @Override
            public Optional<JsonNode> current(UUID userId, UUID id) {
                return activities.findByIdAndUserId(id, userId).map(e -> json.valueToTree(e.state()));
            }

            @Override
            public void apply(UUID userId, UUID id, JsonNode state) {
                Optional<ActivityEntry> found = activities.findByIdAndUserId(id, userId);
                if (state == null) {
                    found.filter(e -> !e.isDeleted()).ifPresent(e -> e.markDeleted(now(clock)));
                    return;
                }
                ActivityEntry.State wanted = json.treeToValue(state, ActivityEntry.State.class);
                found.ifPresentOrElse(
                        e -> e.apply(wanted), () -> activities.save(new ActivityEntry(id, userId, wanted)));
                activities.flush();
            }

            @Override
            public boolean isDeleted(JsonNode state) {
                return isDeletedState(state);
            }

            @Override
            public Optional<LocalDate> occurredOn(JsonNode state) {
                return day(state);
            }

            @Override
            public String describe(UUID userId, JsonNode state) {
                return state.path("description").asString("Activity");
            }
        };
    }

    @Bean
    RevisionStore measurementRevisionStore(
            MeasurementRepository measurements, MeasurementTypeRepository types, JsonMapper json, Clock clock) {
        return new RevisionStore() {
            @Override
            public String entityType() {
                return EntryService.MEASUREMENT;
            }

            @Override
            public Optional<JsonNode> current(UUID userId, UUID id) {
                return measurements.findByIdAndUserId(id, userId).map(e -> json.valueToTree(e.state()));
            }

            @Override
            public void apply(UUID userId, UUID id, JsonNode state) {
                Optional<Measurement> found = measurements.findByIdAndUserId(id, userId);
                if (state == null) {
                    found.filter(e -> !e.isDeleted()).ifPresent(e -> e.markDeleted(now(clock)));
                    return;
                }
                Measurement.State wanted = json.treeToValue(state, Measurement.State.class);
                found.ifPresentOrElse(
                        e -> e.apply(wanted), () -> measurements.save(new Measurement(id, userId, wanted)));
                measurements.flush();
            }

            @Override
            public boolean isDeleted(JsonNode state) {
                return isDeletedState(state);
            }

            @Override
            public Optional<LocalDate> occurredOn(JsonNode state) {
                return day(state);
            }

            /** The type and, unless it's sensitive, the value: "Weight 101.4 kg". */
            @Override
            public String describe(UUID userId, JsonNode state) {
                Measurement.State s = json.treeToValue(state, Measurement.State.class);
                return types.findByIdAndUserId(s.typeId(), userId)
                        .map(type -> {
                            if (s.valueEncrypted()) {
                                return type.getLabel();
                            }
                            return switch (type.getValueKind()) {
                                case NUMBER ->
                                    type.getLabel() + " " + Numbers.plain(s.valueNum()) + " " + type.getUnit();
                                case PAIR ->
                                    type.getLabel() + " " + Numbers.plain(s.valueNum()) + "/"
                                            + Numbers.plain(s.valueNum2()) + " " + type.getUnit();
                                case TEXT -> type.getLabel();
                            };
                        })
                        .orElse("Measurement");
            }
        };
    }

    @Bean
    RevisionStore overrideRevisionStore(OverrideRepository overrides, JsonMapper json, Clock clock) {
        return new RevisionStore() {
            @Override
            public String entityType() {
                return OverrideService.TYPE;
            }

            @Override
            public Optional<JsonNode> current(UUID userId, UUID id) {
                return overrides.findByIdAndUserId(id, userId).map(o -> json.valueToTree(o.state()));
            }

            @Override
            public void apply(UUID userId, UUID id, JsonNode state) {
                Optional<EntryOverride> found = overrides.findByIdAndUserId(id, userId);
                if (state == null) {
                    found.filter(o -> !o.isDeleted()).ifPresent(o -> o.markDeleted(now(clock)));
                    return;
                }
                EntryOverride.State wanted = json.treeToValue(state, EntryOverride.State.class);
                found.ifPresentOrElse(
                        o -> o.apply(wanted), () -> overrides.save(new EntryOverride(id, userId, wanted)));
                overrides.flush();
            }

            @Override
            public boolean isDeleted(JsonNode state) {
                return isDeletedState(state);
            }

            @Override
            public Optional<LocalDate> occurredOn(JsonNode state) {
                JsonNode day = state.path("date");
                return day.isString() ? Optional.of(LocalDate.parse(day.asString())) : Optional.empty();
            }

            @Override
            public String describe(UUID userId, JsonNode state) {
                return "EntryOverride: " + state.path("reason").asString("");
            }
        };
    }

    private static boolean isDeletedState(JsonNode state) {
        JsonNode deleted = state.path("deletedAt");
        return !deleted.isMissingNode() && !deleted.isNull();
    }

    private static Optional<LocalDate> day(JsonNode state) {
        JsonNode day = state.path("occurredOn");
        return day.isString() ? Optional.of(LocalDate.parse(day.asString())) : Optional.empty();
    }

    private static Instant now(Clock clock) {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
