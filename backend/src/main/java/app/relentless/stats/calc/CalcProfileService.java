package app.relentless.stats.calc;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engine.EngineParams;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsApi;
import app.relentless.settings.SettingsCatalog;
import app.relentless.settings.SettingsChangedEvent;
import app.relentless.settings.SettingsService;
import app.relentless.stats.EngineSettings;
import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.ResolvedWindow;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.StatsApi;
import app.relentless.stats.StatsService;
import app.relentless.stats.Window;
import app.relentless.stats.calc.CalcProfileApi.FigurePreview;
import app.relentless.stats.calc.CalcProfileApi.PreviewRequest;
import app.relentless.stats.calc.CalcProfileApi.PreviewResponse;
import app.relentless.stats.calc.CalcProfileApi.Profile;
import app.relentless.stats.calc.CalcProfileApi.ProfilesResponse;
import app.relentless.stats.calc.CalcProfileApi.SaveRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tuning the engine (SPEC §5.8): the engine settings with their descriptions (FR-ENG-01), a side-by-side
 * preview of any change (FR-ENG-02), and a record of every parameter set the user has had in effect,
 * so results can be traced to theirs and an earlier set brought back (FR-ENG-04).
 *
 * <p>The settings themselves stay in {@link SettingsService}; a set is recorded whenever an engine
 * setting changes, however it was changed.
 */
@Service
public class CalcProfileService {

    private static final TypeReference<LinkedHashMap<String, Object>> PARAMS = new TypeReference<>() {};

    private final CalcProfileRepository profiles;
    private final SettingsService settings;
    private final SettingsCatalog catalog;
    private final EngineSettings engineSettings;
    private final SnapshotLoader loader;
    private final StatsService stats;
    private final FigurePreviews figures;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final Clock clock;

    CalcProfileService(
            CalcProfileRepository profiles,
            SettingsService settings,
            SettingsCatalog catalog,
            EngineSettings engineSettings,
            SnapshotLoader loader,
            StatsService stats,
            FigurePreviews figures,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            Clock clock) {
        this.profiles = profiles;
        this.settings = settings;
        this.catalog = catalog;
        this.engineSettings = engineSettings;
        this.loader = loader;
        this.stats = stats;
        this.figures = figures;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProfilesResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        EngineParams current = engineSettings.forUser(userId);
        String currentHash = EngineSettings.hash(current);
        List<SettingsApi.SettingValue> engine = settings.get(userId).settings().stream()
                .filter(s -> EngineParams.KEYS.contains(s.key()))
                .toList();
        List<Profile> history = profiles.findByUserIdOrderByLastUsedAtDesc(userId).stream()
                .map(p -> view(p, currentHash))
                .toList();
        Profile currentView = history.stream()
                .filter(Profile::active)
                .findFirst()
                .orElse(new Profile(null, currentHash, "", current.asSettings(), null, null, true));
        EngineParams defaults = defaults();
        String defaultsHash = EngineSettings.hash(defaults);
        return new ProfilesResponse(
                engine,
                currentView,
                new Profile(
                        null,
                        defaultsHash,
                        "Defaults",
                        defaults.asSettings(),
                        null,
                        null,
                        defaultsHash.equals(currentHash)),
                history);
    }

    /** Changes engine settings and records the new set, with an optional label. */
    @Transactional
    public Profile save(UUID userId, SaveRequest request) {
        rowLevelSecurity.bindUser(userId);
        validate(request.changes());
        settings.update(userId, asJson(request.changes()));
        CalcProfile profile = record(userId);
        if (request.label() != null) {
            profile.setLabel(request.label().strip());
        }
        return view(profiles.saveAndFlush(profile), profile.getParamsHash());
    }

    /** Puts an earlier set back in effect (FR-ENG-04). */
    @Transactional
    public Profile apply(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        CalcProfile profile = profiles.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such parameter set"));
        Map<String, Object> params = json.readValue(profile.getParams(), PARAMS);
        Map<String, Object> changes = new HashMap<>();
        for (String key : EngineParams.KEYS) {
            Object value = params.get(key);
            SettingDefinition definition = catalog.find(key).orElseThrow();
            // Back to the default where it is one, so the setting isn't marked as changed.
            changes.put(key, same(value, definition.defaultValue()) ? null : value);
        }
        settings.update(userId, asJson(changes));
        CalcProfile current = record(userId);
        return view(current, current.getParamsHash());
    }

    /** The body and energy chart with the settings in effect and with the changes, side by side (FR-ENG-02). */
    @Transactional(readOnly = true)
    public PreviewResponse preview(UUID userId, PreviewRequest request) {
        rowLevelSecurity.bindUser(userId);
        validate(request.changes());
        Window window = Window.parse(request.window() == null ? "all" : request.window());
        Snapshot current = loader.load(userId);
        Map<String, Object> changes = withDefaultsForNulls(request.changes());
        Snapshot proposed;
        try {
            proposed = loader.load(userId, changes);
        } catch (IllegalArgumentException e) {
            throw new InvalidWindowException(e.getMessage());
        }
        ResolvedWindow resolved = current.resolve(window);
        StatsApi.ChartResponse before = stats.bodyEnergy(current, resolved);
        StatsApi.ChartResponse after = stats.bodyEnergy(proposed, proposed.resolve(window));
        FigurePreview figure = request.figure() == null
                ? null
                : figures.preview(userId, request.figure(), request.date(), current, proposed, resolved, before, after);
        return new PreviewResponse(before, after, figure);
    }

    /** Records the set now in effect whenever an engine setting changes (FR-ENG-04). */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSettingsChanged(SettingsChangedEvent event) {
        if (event.keys().stream().anyMatch(EngineParams.KEYS::contains)) {
            record(event.userId());
        }
    }

    private CalcProfile record(UUID userId) {
        EngineParams params = engineSettings.forUser(userId);
        String hash = EngineSettings.hash(params);
        CalcProfile profile = profiles.findByUserIdAndParamsHash(userId, hash)
                .orElseGet(() -> new CalcProfile(
                        UUID.randomUUID(),
                        userId,
                        json.writeValueAsString(params.asSettings()),
                        hash,
                        "",
                        clock.instant()));
        profile.used(clock.instant());
        return profiles.saveAndFlush(profile);
    }

    private void validate(Map<String, Object> changes) {
        List<Map<String, String>> errors = new ArrayList<>();
        changes.forEach((key, value) -> {
            if (!EngineParams.KEYS.contains(key)) {
                errors.add(Map.of("field", key, "message", "is not an engine setting"));
                return;
            }
            if (value == null) {
                return;
            }
            catalog.find(key)
                    .flatMap(definition -> definition.problemWith(json.valueToTree(value)))
                    .ifPresent(problem -> errors.add(Map.of("field", key, "message", problem)));
        });
        if (!errors.isEmpty()) {
            throw new InvalidParamsException(errors);
        }
    }

    private Map<String, Object> withDefaultsForNulls(Map<String, Object> changes) {
        Map<String, Object> resolved = new HashMap<>();
        changes.forEach((key, value) -> {
            if (value == null && !key.equals("bmr.startKcal")) {
                resolved.put(key, plain(catalog.find(key).orElseThrow().defaultValue()));
            } else {
                resolved.put(key, value);
            }
        });
        return resolved;
    }

    private EngineParams defaults() {
        Map<String, Object> values = new HashMap<>();
        for (String key : EngineParams.KEYS) {
            values.put(key, plain(catalog.find(key).orElseThrow().defaultValue()));
        }
        return EngineParams.from(values);
    }

    private Map<String, JsonNode> asJson(Map<String, Object> changes) {
        Map<String, JsonNode> nodes = new HashMap<>();
        changes.forEach((key, value) -> nodes.put(key, value == null ? null : json.valueToTree(value)));
        return nodes;
    }

    private Profile view(CalcProfile profile, String currentHash) {
        return new Profile(
                profile.getId(),
                profile.getParamsHash(),
                profile.getLabel(),
                json.readValue(profile.getParams(), PARAMS),
                profile.getCreatedAt(),
                profile.getLastUsedAt(),
                profile.getParamsHash().equals(currentHash));
    }

    private static Object plain(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber()) {
            return node.intValue();
        }
        if (node.isNumber()) {
            return node.doubleValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.stringValue();
    }

    private static boolean same(Object value, JsonNode defaultValue) {
        if (value == null || defaultValue == null || defaultValue.isNull()) {
            return value == null && (defaultValue == null || defaultValue.isNull());
        }
        if (value instanceof Number number && defaultValue.isNumber()) {
            return new BigDecimal(number.toString()).compareTo(defaultValue.decimalValue()) == 0;
        }
        if (value instanceof Boolean flag && defaultValue.isBoolean()) {
            return flag == defaultValue.booleanValue();
        }
        return defaultValue.isString() && defaultValue.stringValue().equals(value.toString());
    }
}
