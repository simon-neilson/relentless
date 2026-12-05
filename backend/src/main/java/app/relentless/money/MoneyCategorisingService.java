package app.relentless.money;

import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.money.MoneyApi.MoneyBatchRequest;
import app.relentless.money.MoneyApi.MoneyBatchResponse;
import app.relentless.money.MoneyApi.MoneyRuleOrderRequest;
import app.relentless.money.MoneyApi.MoneyRuleRequest;
import app.relentless.money.MoneyApi.MoneyRuleResult;
import app.relentless.money.MoneyApi.MoneyRuleView;
import app.relentless.money.MoneyApi.MoneyRulesResponse;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Your rules for categorising, and reviewing many records at once (FR-MON-05). Applying a rule to the
 * records already here, or a batch, is one changeset, so Undo takes it back whole. A record you placed
 * yourself is never moved by a rule.
 */
@Service
public class MoneyCategorisingService {

    private final MoneyService money;
    private final MoneyRuleRepository rules;
    private final MoneyCategoryRepository categories;
    private final MoneyTransactionRepository transactions;
    private final MoneyTransactionRevisionStore revisions;
    private final ChangesetService changesets;
    private final Clock clock;

    MoneyCategorisingService(
            MoneyService money,
            MoneyRuleRepository rules,
            MoneyCategoryRepository categories,
            MoneyTransactionRepository transactions,
            MoneyTransactionRevisionStore revisions,
            ChangesetService changesets,
            Clock clock) {
        this.money = money;
        this.rules = rules;
        this.categories = categories;
        this.transactions = transactions;
        this.revisions = revisions;
        this.changesets = changesets;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MoneyRulesResponse rules(UUID userId) {
        money.on(userId);
        return new MoneyRulesResponse(rules.findByUserIdOrderByPosition(userId).stream()
                .map(MoneyCategorisingService::view)
                .toList());
    }

    /** A new rule, tried first. With applyToPast it also places the matching records not yet placed. */
    @Transactional
    public MoneyRuleResult createRule(UUID userId, MoneyRuleRequest request) {
        money.on(userId);
        MoneyRule rule = new MoneyRule(UUID.randomUUID(), userId, 0);
        set(userId, rule, request);
        List<MoneyRule> existing = rules.findByUserIdOrderByPosition(userId);
        for (int i = 0; i < existing.size(); i++) {
            existing.get(i).setPosition(i + 1);
        }
        rules.save(rule);
        rules.flush();
        return applied(userId, rule, request);
    }

    @Transactional
    public MoneyRuleResult updateRule(UUID userId, UUID id, MoneyRuleRequest request) {
        money.on(userId);
        MoneyRule rule = rule(userId, id);
        set(userId, rule, request);
        rules.flush();
        return applied(userId, rule, request);
    }

    @Transactional
    public void deleteRule(UUID userId, UUID id) {
        money.on(userId);
        rules.delete(rule(userId, id));
    }

    @Transactional
    public MoneyRulesResponse reorder(UUID userId, MoneyRuleOrderRequest request) {
        money.on(userId);
        List<MoneyRule> all = rules.findByUserIdOrderByPosition(userId);
        Set<UUID> ids = new LinkedHashSet<>(request.ids());
        Set<UUID> mine = new HashSet<>();
        all.forEach(r -> mine.add(r.getId()));
        if (ids.size() != request.ids().size() || !ids.equals(mine)) {
            throw Problems.badRequest("Give every one of your rules, each once, in the order to try them.");
        }
        List<UUID> order = new ArrayList<>(ids);
        for (MoneyRule r : all) {
            r.setPosition(order.indexOf(r.getId()));
        }
        rules.flush();
        return rules(userId);
    }

    /** Places many records in one category, confirms their categories, or deletes them, as one change. */
    @Transactional
    public MoneyBatchResponse batch(UUID userId, MoneyBatchRequest request) {
        UUID rCategoryId = request.categoryId();
        boolean delete = Boolean.TRUE.equals(request.delete());
        boolean confirm = Boolean.TRUE.equals(request.confirm());
        money.on(userId);
        if ((rCategoryId != null ? 1 : 0) + (delete ? 1 : 0) + (confirm ? 1 : 0) != 1) {
            throw Problems.badRequest("Choose a category, confirm or delete: one of them.");
        }
        if (rCategoryId != null) {
            category(userId, rCategoryId);
        }
        List<MoneyTransaction> found = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(request.ids())) {
            MoneyTransaction t = transactions
                    .findByIdAndUserId(id, userId)
                    .filter(x -> x.getDeletedAt() == null)
                    .orElseThrow(() -> Problems.notFound("There's no such money record."));
            // Confirming leaves out a record with no category, and one already confirmed.
            if (!confirm || (t.getCategoryId() != null && !t.isCategoryConfirmed())) {
                found.add(t);
            }
        }
        if (found.isEmpty()) {
            return new MoneyBatchResponse(0, null);
        }
        Changeset changeset = changesets.open(
                userId,
                ChangeOrigin.FORM,
                delete
                        ? "Deleted money records"
                        : confirm ? "Confirmed money records' categories" : "Placed money records in a category",
                null,
                null);
        for (MoneyTransaction t : found) {
            JsonNode before = revisions.state(t);
            if (delete) {
                t.delete(clock.instant());
            } else {
                t.categorise(confirm ? t.getCategoryId() : rCategoryId, true);
            }
            transactions.save(t);
            changesets.record(
                    changeset, MoneyTransactionRevisionStore.ENTITY_TYPE, t.getId(), before, revisions.state(t));
        }
        return new MoneyBatchResponse(found.size(), changeset.getId());
    }

    /** Your rules, for the export (FR-DATA-01). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        return rules.findByUserIdOrderByPosition(userId).stream()
                .map(r -> Map.<String, Object>of("rule", view(r)))
                .toList();
    }

    private MoneyRuleResult applied(UUID userId, MoneyRule rule, MoneyRuleRequest request) {
        if (!Boolean.TRUE.equals(request.applyToPast())) {
            return new MoneyRuleResult(view(rule), 0, null);
        }
        MoneyCategoriser.Rule r = new MoneyCategoriser.Rule(
                rule.getMatchText(), rule.getMinCents(), rule.getMaxCents(), rule.getAccountId(), rule.getCategoryId());
        Changeset changeset = null;
        int applied = 0;
        for (MoneyTransaction t : transactions.findByUserId(userId)) {
            if (t.getDeletedAt() != null
                    || t.isCategoryConfirmed()
                    || !MoneyCategoriser.matches(
                            r,
                            t.getAccountId(),
                            t.getAmountCents(),
                            MoneyCategoriser.normal(t.getDescriptionClean()))) {
                continue;
            }
            if (changeset == null) {
                changeset = changesets.open(userId, ChangeOrigin.FORM, "Applied a money rule", null, null);
            }
            JsonNode before = revisions.state(t);
            t.categorise(rule.getCategoryId(), true);
            transactions.save(t);
            changesets.record(
                    changeset, MoneyTransactionRevisionStore.ENTITY_TYPE, t.getId(), before, revisions.state(t));
            applied++;
        }
        return new MoneyRuleResult(view(rule), applied, changeset == null ? null : changeset.getId());
    }

    private void set(UUID userId, MoneyRule rule, MoneyRuleRequest request) {
        String text = request.matchText() == null ? "" : request.matchText().strip();
        Long min = request.minCents();
        Long max = request.maxCents();
        UUID accountId = request.accountId();
        if (text.isEmpty()) {
            throw Problems.badRequest("A rule needs the words to look for.");
        }
        if (min != null && max != null && min > max) {
            throw Problems.badRequest("The least amount is more than the most.");
        }
        if (accountId != null) {
            money.account(userId, accountId);
        }
        MoneyCategory category = category(userId, request.categoryId());
        if (category.getArchivedAt() != null) {
            throw Problems.badRequest("That category is archived.");
        }
        // A rule is matched against cleaned descriptions, where long numbers are masked, so its text is too.
        String masked = MoneyDescriptions.mask(text);
        rule.set(masked == null ? text : masked, min, max, accountId, category.getId());
    }

    private MoneyCategory category(UUID userId, @Nullable UUID id) {
        if (id == null) {
            throw Problems.badRequest("Choose a category.");
        }
        return categories
                .findByIdAndUserId(id, userId)
                .orElseThrow(() -> Problems.badRequest("That category isn't one of yours."));
    }

    private MoneyRule rule(UUID userId, UUID id) {
        return rules.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("There's no such rule."));
    }

    private static MoneyRuleView view(MoneyRule r) {
        return new MoneyRuleView(
                r.getId(),
                r.getPosition(),
                r.getMatchText(),
                r.getMinCents(),
                r.getMaxCents(),
                r.getAccountId(),
                r.getCategoryId());
    }
}
