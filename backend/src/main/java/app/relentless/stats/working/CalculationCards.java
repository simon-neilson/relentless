package app.relentless.stats.working;

import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.Explainer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Each Show the working figure's calculation card (FR-TRD-11): what its calculation uses, ignores
 * and can't tell, and the settings it uses, from the versioned {@code stats/calculation-cards.yml}.
 * The coach on a working sheet is bounded by it. Checked at start-up: every figure has a card, and
 * every setting a card names is one the catalogue knows.
 */
@Component
public final class CalculationCards {

    static final String RESOURCE = "stats/calculation-cards.yml";

    /**
     * @param name the figure's name on its sheet
     * @param what what the figure is, in a sentence
     * @param settings the engine settings the figure uses, by key
     */
    public record Card(
            String figure,
            String name,
            String what,
            List<String> uses,
            List<String> ignores,
            List<String> cantTell,
            List<String> settings) {

        public Card {
            uses = uses == null ? List.of() : List.copyOf(uses);
            ignores = ignores == null ? List.of() : List.copyOf(ignores);
            cantTell = cantTell == null ? List.of() : List.copyOf(cantTell);
            settings = settings == null ? List.of() : List.copyOf(settings);
        }
    }

    record CardsFile(int version, Map<String, String> settingNames, List<Card> cards) {}

    private final int version;
    private final Map<String, Card> cards;
    private final Map<String, String> settingNames;

    @Autowired
    public CalculationCards(SettingsCatalog catalog) {
        this(new ClassPathResource(RESOURCE), catalog);
    }

    CalculationCards(Resource resource, SettingsCatalog catalog) {
        CardsFile file = read(resource);
        Map<String, Card> byFigure = new LinkedHashMap<>();
        for (Card card : file.cards()) {
            for (String key : card.settings()) {
                if (catalog.find(key).isEmpty()) {
                    throw new IllegalStateException(
                            "The card for " + card.figure() + " in " + RESOURCE + " names an unknown setting " + key);
                }
                if (file.settingNames() == null || !file.settingNames().containsKey(key)) {
                    throw new IllegalStateException(RESOURCE + " has no plain name for the setting " + key);
                }
            }
            if (byFigure.put(card.figure(), card) != null) {
                throw new IllegalStateException("The figure " + card.figure() + " is in " + RESOURCE + " twice");
            }
        }
        for (String figure : Explainer.FIGURES) {
            if (!byFigure.containsKey(figure)) {
                throw new IllegalStateException(RESOURCE + " has no card for " + figure);
            }
        }
        this.version = file.version();
        this.cards = byFigure;
        this.settingNames = Map.copyOf(file.settingNames());
    }

    public int version() {
        return version;
    }

    /** The card for a figure; {@code bmr.raw} shares resting burn's, and a trend metric weight's. */
    public Optional<Card> find(String figure) {
        if (figure == null) {
            return Optional.empty();
        }
        Card card = cards.get(figure);
        if (card != null) {
            return Optional.of(card);
        }
        if (figure.equals("bmr.raw")) {
            return Optional.of(cards.get("bmr.estimate"));
        }
        if (figure.endsWith(".trend")) {
            return Optional.of(cards.get("weight.trend"));
        }
        return Optional.empty();
    }

    /** A setting's name in plain words, as the sheet shows it. */
    public String settingName(String key) {
        return settingNames.getOrDefault(key, key);
    }

    private static CardsFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, CardsFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
