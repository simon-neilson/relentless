package app.relentless.demo;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The made-up people demo profiles are built from: {@code resources/demo/personas/*.json}. */
@Component
final class Personas {

    private static final Pattern KEY = Pattern.compile("^[a-z][a-z0-9_]{0,39}$");

    private final Map<String, Persona> byKey;
    private final List<Persona> ordered;

    @Autowired
    Personas(JsonMapper json) throws IOException {
        this(load(json, "classpath:demo/personas/*.json"));
    }

    Personas(List<Persona> personas) {
        Map<String, Persona> map = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Persona p : personas.stream()
                .sorted(Comparator.comparingInt(Persona::position))
                .toList()) {
            if (p.key() == null || !KEY.matcher(p.key()).matches() || !seen.add(p.key())) {
                throw new IllegalStateException("A demo persona has a missing, bad or repeated key: " + p.key());
            }
            if (p.name() == null || p.name().isBlank() || p.profile() == null || p.historyDays() < 14) {
                throw new IllegalStateException("Demo persona " + p.key() + " needs a name, a profile and 14+ days");
            }
            map.put(p.key(), p);
        }
        this.byKey = Map.copyOf(map);
        this.ordered = List.copyOf(map.values());
    }

    private static List<Persona> load(JsonMapper json, String pattern) throws IOException {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources(pattern);
        List<Persona> out = new ArrayList<>();
        for (Resource file : files) {
            try (InputStream in = file.getInputStream()) {
                out.add(json.readValue(in, Persona.class));
            }
        }
        return out;
    }

    /** Every persona, in the chooser's order. */
    List<Persona> all() {
        return ordered;
    }

    Optional<Persona> get(String key) {
        return Optional.ofNullable(key == null ? null : byKey.get(key));
    }
}
