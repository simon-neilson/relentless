package app.relentless.stats.working;

import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.Explainer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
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
 * The coach on a working sheet is bounded by it. A figure with more than one method has a card for
 * each: the usual one, and one that stands in while the other method is chosen. Checked at start-up:
 * every figure has a card, and every setting a card names is one the catalogue knows.
 */
@Component
public final class CalculationCards {

    static final String RESOURCE = "stats/calculation-cards.yml";

    /**
     * @param name the figure's name on its sheet
     * @param what what the figure is, in a sentence
     * @param settings the engine settings the figure uses, by key
     * @param when null for the figure's usual card; otherwise when this one stands in for it
     */
    public record Card(
            String figure,
            String name,
            String what,
            List<String> uses,
            List<String> ignores,
            List<String> cantTell,
            List<String> settings,
            When when) {

        public Card {
            uses = uses == null ? List.of() : List.copyOf(uses);
            ignores = ignores == null ? List.of() : List.copyOf(ignores);
            cantTell = cantTell == null ? List.of() : List.copyOf(cantTell);
            settings = settings == null ? List.of() : List.copyOf(settings);
        }
    }

    /**
     * When a card stands in for its figure's usual one: while a choice setting has this value, such
     * as another method of working the figure out, which uses and ignores different things.
     */
    public record When(String setting, String is) {}

    record CardsFile(int version, Map<String, String> settingNames, List<Card> cards) {}

    private final int version;
    private final Map<String, Card> cards;
    private final Map<String, List<Card>> standIns;
    private final Map<String, String> settingNames;

    @Autowired
    public CalculationCards(SettingsCatalog catalog) {
        this(new ClassPathResource(RESOURCE), catalog);
    }

    CalculationCards(Resource resource, SettingsCatalog catalog) {
        CardsFile file = read(resource);
        Map<String, Card> byFigure = new LinkedHashMap<>();
        Map<String, List<Card>> others = new LinkedHashMap<>();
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
            When when = card.when();
            if (when != null) {
                boolean known = when.setting() != null
                        && when.is() != null
                        && catalog.find(when.setting())
                                .filter(setting -> setting.choices().contains(when.is()))
                                .isPresent();
                if (!known) {
                    throw new IllegalStateException("The card for " + card.figure() + " in " + RESOURCE
                            + " stands in when " + when.setting() + " is " + when.is()
                            + ", which isn't a choice the catalogue knows");
                }
                others.computeIfAbsent(card.figure(), figure -> new ArrayList<>())
                        .add(card);
            } else if (byFigure.put(card.figure(), card) != null) {
                throw new IllegalStateException("The figure " + card.figure() + " is in " + RESOURCE + " twice");
            }
        }
        for (String figure : Explainer.FIGURES) {
            if (!byFigure.containsKey(figure)) {
                throw new IllegalStateException(RESOURCE + " has no card for " + figure);
            }
        }
        for (String figure : others.keySet()) {
            if (!byFigure.containsKey(figure)) {
                throw new IllegalStateException(RESOURCE + " has a stand-in card for " + figure + " and no usual one");
            }
        }
        this.version = file.version();
        this.cards = byFigure;
        this.standIns = others;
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

    /**
     * The card for a figure as it's worked out now: the one that stands in for the usual card while
     * one of these settings has its value, or the usual one.
     *
     * @param settings the person's settings now, by key
     */
    public Optional<Card> find(String figure, Map<String, ?> settings) {
        Optional<Card> usual = find(figure);
        if (usual.isEmpty()) {
            return usual;
        }
        for (Card other : standIns.getOrDefault(usual.get().figure(), List.of())) {
            if (other.when()
                    .is()
                    .equals(String.valueOf(settings.get(other.when().setting())))) {
                return Optional.of(other);
            }
        }
        return usual;
    }

    /** Every card for a figure: the usual one, then any that stand in for it. */
    List<Card> all(String figure) {
        List<Card> all = new ArrayList<>();
        find(figure).ifPresent(usual -> {
            all.add(usual);
            all.addAll(standIns.getOrDefault(usual.figure(), List.of()));
        });
        return all;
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
