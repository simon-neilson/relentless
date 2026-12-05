package app.relentless.sync;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The Health Connect data-type registry (FR-DEV-02), loaded at start-up from the versioned {@code
 * sync/health-connect-types.yml} resource rather than Java constants (P1). The file is checked when
 * it loads, so a bad entry stops the app from starting.
 */
@Component
public final class HealthConnectTypes {

    static final String RESOURCE = "sync/health-connect-types.yml";

    /** Matches the check on {@code health_sync_state.record_type}. */
    private static final Pattern KEY = Pattern.compile("[a-zA-Z][a-zA-Z0-9]{0,39}");

    private static final Pattern MEASUREMENT_TYPE = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private final int version;
    private final Map<String, DataType> byKey;

    @Autowired
    public HealthConnectTypes() {
        this(new ClassPathResource(RESOURCE));
    }

    HealthConnectTypes(Resource resource) {
        RegistryFile file = read(resource);
        if (file.version() == null || file.version() < 1) {
            throw invalid("'version' must be a positive number");
        }
        if (file.types() == null || file.types().isEmpty()) {
            throw invalid("There are no types");
        }
        Map<String, DataType> types = new LinkedHashMap<>();
        Map<String, String> measurementTypes = new LinkedHashMap<>();
        for (TypeEntry entry : file.types()) {
            DataType type = type(entry);
            if (types.put(type.key(), type) != null) {
                throw invalid("Type " + type.key() + " is there twice");
            }
            if (type.measurementType() != null) {
                String other = measurementTypes.put(type.measurementType(), type.key());
                if (other != null) {
                    throw invalid("Types " + other + " and " + type.key() + " are both measurement type "
                            + type.measurementType());
                }
            }
        }
        this.version = file.version();
        this.byKey = types;
    }

    public int version() {
        return version;
    }

    /** Every type, in the file's order. */
    public List<DataType> all() {
        return List.copyOf(byKey.values());
    }

    /** The types the phone reads from a hub, in the file's order. */
    public List<DataType> readBy(Hub hub) {
        return byKey.values().stream().filter(type -> type.readBy(hub)).toList();
    }

    public Optional<DataType> find(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    /** The type that becomes measurements of this measurement type, if any. */
    public Optional<DataType> forMeasurementType(String measurementType) {
        return byKey.values().stream()
                .filter(type -> measurementType.equals(type.measurementType()))
                .findFirst();
    }

    public List<DataType> storedAs(StoredAs storedAs) {
        return byKey.values().stream()
                .filter(type -> type.storedAs() == storedAs)
                .toList();
    }

    private static DataType type(TypeEntry entry) {
        String key = entry.key();
        if (key == null || !KEY.matcher(key).matches()) {
            throw invalid("Type '" + key + "' needs a key of letters and digits, starting with a letter");
        }
        String name = "Type " + key;
        if (blank(entry.record()) && blank(entry.appleHealth())) {
            throw invalid(name + " needs its Health Connect record type, its Apple Health type, or both");
        }
        StoredAs storedAs = parse(StoredAs.class, entry.storedAs(), name + " storedAs");
        Aggregation aggregation = parse(Aggregation.class, entry.aggregation(), name + " aggregation");
        DefaultState defaultState = parse(DefaultState.class, entry.defaultState(), name + " default");
        if (entry.claudeSees() == null) {
            throw invalid(name + " needs claudeSees");
        }
        checkPositive(entry.retentionDays(), name + " retentionDays");
        checkPositive(entry.staleAfterHours(), name + " staleAfterHours");
        boolean measurement = storedAs == StoredAs.MEASUREMENT;
        if (measurement != (entry.measurementType() != null)) {
            throw invalid(name + (measurement ? " needs a measurementType" : " can't have a measurementType"));
        }
        if (measurement && !MEASUREMENT_TYPE.matcher(entry.measurementType()).matches()) {
            throw invalid(name + " needs a measurementType of lower case letters, digits and underscores");
        }
        if (entry.mergeTolerance() != null && (!measurement || entry.mergeTolerance() < 0)) {
            throw invalid(name + " can only have a mergeTolerance of 0 or more, as a measurement");
        }
        if (storedAs == StoredAs.NOT_IMPORTED && defaultState != DefaultState.DISABLED) {
            throw invalid(name + " isn't imported, so it must be disabled");
        }
        return new DataType(
                key,
                blank(entry.record()) ? null : entry.record(),
                blank(entry.appleHealth()) ? null : entry.appleHealth(),
                storedAs,
                aggregation,
                defaultState,
                entry.claudeSees(),
                entry.retentionDays(),
                entry.staleAfterHours(),
                entry.unit(),
                entry.measurementType(),
                entry.mergeTolerance());
    }

    /** Turns a camelCase name from the file, such as {@code dailyActivity}, into the enum constant. */
    private static <E extends Enum<E>> E parse(Class<E> type, String value, String what) {
        if (value == null) {
            throw invalid(what + " is missing");
        }
        String constant = value.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
        try {
            return Enum.valueOf(type, constant);
        } catch (IllegalArgumentException e) {
            throw invalid(what + " '" + value + "' isn't known");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static void checkPositive(Integer value, String what) {
        if (value != null && value < 1) {
            throw invalid(what + " must be at least 1");
        }
    }

    private static RegistryFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, RegistryFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(RESOURCE + ": " + message);
    }

    record RegistryFile(Integer version, List<TypeEntry> types) {}

    record TypeEntry(
            String key,
            String record,
            String appleHealth,
            String storedAs,
            String aggregation,
            @JsonProperty("default") String defaultState,
            Boolean claudeSees,
            Integer retentionDays,
            Integer staleAfterHours,
            String unit,
            String measurementType,
            Double mergeTolerance) {}
}
