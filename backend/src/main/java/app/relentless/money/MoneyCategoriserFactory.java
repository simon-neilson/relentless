package app.relentless.money;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Builds a person's {@link MoneyCategoriser} from their rules and categories, read once. */
@Component
class MoneyCategoriserFactory {

    private final MoneyRuleRepository rules;
    private final MoneyCategoryRepository categories;
    private final MoneyStarters starters;

    MoneyCategoriserFactory(MoneyRuleRepository rules, MoneyCategoryRepository categories, MoneyStarters starters) {
        this.rules = rules;
        this.categories = categories;
        this.starters = starters;
    }

    /** Call inside a transaction already bound to the person. */
    MoneyCategoriser forUser(UUID userId) {
        List<MoneyCategory> open = categories.findByUserIdOrderByPosition(userId).stream()
                .filter(c -> c.getArchivedAt() == null)
                .toList();
        Set<UUID> inUse = open.stream().map(MoneyCategory::getId).collect(Collectors.toSet());
        Map<String, UUID> byStarter = new HashMap<>();
        for (MoneyCategory c : open) {
            String key = c.getStarterKey();
            if (key != null) {
                byStarter.put(key, c.getId());
            }
        }
        List<MoneyCategoriser.Rule> list = rules.findByUserIdOrderByPosition(userId).stream()
                .filter(r -> inUse.contains(r.getCategoryId()))
                .map(r -> new MoneyCategoriser.Rule(
                        r.getMatchText(), r.getMinCents(), r.getMaxCents(), r.getAccountId(), r.getCategoryId()))
                .toList();
        return new MoneyCategoriser(list, starters.words(), byStarter);
    }
}
