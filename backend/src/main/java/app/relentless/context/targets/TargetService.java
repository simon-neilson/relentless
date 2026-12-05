package app.relentless.context.targets;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.context.ContextService.SectionRef;
import app.relentless.context.ContextService.SectionText;
import app.relentless.context.SectionStatus;
import app.relentless.context.UserToday;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Derived targets: the measurable targets a context section implies (FR-CTX-06).
 *
 * <p>Claude proposes them after a section changes; the user confirms, edits or rejects each one,
 * or adds their own. Only confirmed targets reach the app, the engine and the coach. Every target
 * belongs to a section, and every change keeps a version. The name and rationale of a target from
 * a sensitive section are stored encrypted, like the section (SPEC §9.2).
 *
 * <p>{@link #confirmedLines} feeds the coach's prompts, through {@link TargetPromptSource}.
 *
 * <p>{@link #confirmed} feeds Today's ticks and the charts' target lines, through {@link StatsTargets}.
 */
@Service
public class TargetService {

    private static final String TEXT_FIELD = "derived_target.text";
    private static final int MAX_PER_SECTION = 30;

    private final DerivedTargetRepository targets;
    private final DerivedTargetVersionRepository versions;
    private final ContextService context;
    private final TargetProposer proposer;
    private final UserToday today;
    private final RowLevelSecurity rowLevelSecurity;
    private final FieldCipher cipher;
    private final AuditService audit;
    private final TransactionTemplate transactions;
    private final Clock clock;

    TargetService(
            DerivedTargetRepository targets,
            DerivedTargetVersionRepository versions,
            ContextService context,
            TargetProposer proposer,
            UserToday today,
            RowLevelSecurity rowLevelSecurity,
            FieldCipher cipher,
            AuditService audit,
            TransactionTemplate transactions,
            Clock clock) {
        this.targets = targets;
        this.versions = versions;
        this.context = context;
        this.proposer = proposer;
        this.today = today;
        this.rowLevelSecurity = rowLevelSecurity;
        this.cipher = cipher;
        this.audit = audit;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** A proposal in words, as the app shows targets. */
    public static String summaryOf(TargetProposal p) {
        return TargetWords.summary(
                p.name(), p.comparator(), p.value(), p.valueHigh(), p.unit(), p.cadence(), p.validTo());
    }

    /** Every target, or only those of one section or with one status. */
    @Transactional
    public TargetsApi.TargetsResponse list(UUID userId, UUID sectionId, TargetStatus status) {
        rowLevelSecurity.bindUser(userId);
        return new TargetsApi.TargetsResponse(listBound(userId, sectionId, status));
    }

    /** As {@link #list}, for callers already inside a transaction bound to the user. */
    public List<TargetsApi.Target> listBound(UUID userId, UUID sectionId, TargetStatus status) {
        Map<UUID, SectionRef> sections = sections(userId);
        List<DerivedTarget> found = sectionId == null
                ? targets.findByUserIdOrderByCreatedAtAscIdAsc(userId)
                : targets.findBySectionIdAndUserIdOrderByCreatedAtAscIdAsc(sectionId, userId);
        List<UUID> order = new ArrayList<>(sections.keySet());
        return read(
                userId,
                found.stream()
                        .filter(t -> status == null || t.getStatus() == status)
                        .sorted(Comparator.comparingInt((DerivedTarget t) -> order.indexOf(t.getSectionId())))
                        .toList(),
                sections);
    }

    /** Confirmed targets that apply on the date, for the app and the engine. */
    @Transactional
    public List<TargetsApi.Target> confirmed(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return listBound(userId, null, TargetStatus.CONFIRMED).stream()
                .filter(t -> t.validFrom() == null || !t.validFrom().isAfter(date))
                .filter(t -> t.validTo() == null || !t.validTo().isBefore(date) || t.cadence() == TargetCadence.BY_DATE)
                .toList();
    }

    /**
     * A confirmed target as a goal (SPEC §4.18): with the user's priority, whether it shows on
     * Today, and when it was added, which a by-date goal starts from.
     */
    public record Goal(TargetsApi.Target target, Integer priority, boolean showOnToday, java.time.Instant createdAt) {}

    /**
     * Confirmed targets that apply on the date, as goals in the user's order: by priority, then
     * those with none, oldest first. For callers already inside a transaction bound to the user.
     */
    public List<Goal> goalsBound(UUID userId, LocalDate date) {
        Map<UUID, SectionRef> sections = sections(userId);
        List<UUID> sectionOrder = new ArrayList<>(sections.keySet());
        List<DerivedTarget> found = targets.findByUserIdOrderByCreatedAtAscIdAsc(userId).stream()
                .filter(t -> t.getStatus() == TargetStatus.CONFIRMED)
                .filter(t -> t.getValidFrom() == null || !t.getValidFrom().isAfter(date))
                .filter(t -> t.getValidTo() == null
                        || !t.getValidTo().isBefore(date)
                        || t.getCadence() == TargetCadence.BY_DATE)
                .sorted(Comparator.comparingInt(
                                (DerivedTarget t) -> t.getPriority() == null ? Integer.MAX_VALUE : t.getPriority())
                        .thenComparingInt(t -> sectionOrder.indexOf(t.getSectionId())))
                .toList();
        List<TargetsApi.Target> read = read(userId, found, sections);
        List<Goal> goals = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < found.size(); i++) {
            DerivedTarget t = found.get(i);
            TargetsApi.Target target = read.get(i);
            // The same goal confirmed twice, such as from two sections or two interviews, is one goal:
            // the first in the order stands for both.
            if (!seen.add(sameGoal(target))) {
                continue;
            }
            goals.add(new Goal(target, t.getPriority(), t.isShowOnToday(), t.getCreatedAt()));
        }
        return goals;
    }

    /**
     * Retired targets as goals, for Past goals (FR-GOAL-22), most recently retired first. For
     * callers already inside a transaction bound to the user.
     */
    public List<Goal> retiredGoalsBound(UUID userId) {
        Map<UUID, SectionRef> sections = sections(userId);
        List<DerivedTarget> found = targets.findByUserIdOrderByCreatedAtAscIdAsc(userId).stream()
                .filter(t -> t.getStatus() == TargetStatus.RETIRED)
                .toList();
        List<TargetsApi.Target> read = read(userId, found, sections);
        List<Goal> goals = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            DerivedTarget t = found.get(i);
            goals.add(new Goal(read.get(i), t.getPriority(), false, t.getCreatedAt()));
        }
        goals.sort(Comparator.comparing((Goal g) -> g.target().updatedAt()).reversed());
        return goals;
    }

    /** What makes two goals the same: what they measure and the target they set, not their names. */
    static String sameGoal(TargetsApi.Target t) {
        return String.join(
                "|",
                StatsTargets.statsMetric(t.metric()).orElse(t.metric()),
                String.valueOf(t.comparator()),
                t.value() == null ? "" : t.value().stripTrailingZeros().toPlainString(),
                t.valueHigh() == null ? "" : t.valueHigh().stripTrailingZeros().toPlainString(),
                String.valueOf(t.cadence()),
                String.valueOf(t.validTo()));
    }

    /** Where a goal goes: its place in the order, and whether it shows on Today. */
    public record Place(UUID id, boolean showOnToday) {}

    /**
     * Sets the goals' order and whether each shows on Today (FR-GOAL-06): the first listed comes
     * first. Goals left out keep their settings and go after.
     */
    @Transactional
    public void place(UUID userId, List<Place> places) {
        rowLevelSecurity.bindUser(userId);
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        int priority = 0;
        for (Place place : places) {
            if (!seen.add(place.id())) {
                throw Problems.badRequest("A goal is listed twice.");
            }
            DerivedTarget target = load(userId, place.id());
            target.setPlace(priority++, place.showOnToday());
        }
        for (DerivedTarget other : targets.findByUserIdOrderByCreatedAtAscIdAsc(userId)) {
            if (!seen.contains(other.getId()) && other.getPriority() != null) {
                target(other, priority++);
            }
        }
    }

    private static void target(DerivedTarget t, int priority) {
        t.setPlace(priority, t.isShowOnToday());
    }

    /**
     * A confirmed habit goal (FR-GOAL-01), for ticking it off. For callers already inside a
     * transaction bound to the user.
     *
     * @throws org.springframework.web.ErrorResponseException 404 when there's no such goal, 400
     *     when it isn't a confirmed habit
     */
    public void requireHabitBound(UUID userId, UUID targetId) {
        DerivedTarget target = load(userId, targetId);
        if (target.getStatus() != TargetStatus.CONFIRMED || !isHabit(target.getMetric())) {
            throw Problems.badRequest("Only a confirmed habit goal can be ticked.");
        }
    }

    /**
     * Records a change to a goal's milestones as a new version of the goal (FR-GOAL-18), and gives
     * an ongoing goal the date its milestones run to, which makes it a goal by that date. For callers
     * already inside a transaction bound to the user.
     *
     * @param due the goal's new date, or null to keep it
     * @param milestones the plan and milestones as they now stand, as JSON; null for none
     */
    public TargetsApi.Target recordMilestonesBound(UUID userId, UUID targetId, LocalDate due, String milestones) {
        DerivedTarget target = load(userId, targetId);
        if (target.getStatus() != TargetStatus.CONFIRMED) {
            throw Problems.badRequest("Only an active goal can have milestones.");
        }
        if (due != null) {
            target.setMeasure(
                    target.getMetric(),
                    target.getComparator(),
                    target.getValue(),
                    target.getValueHigh(),
                    target.getUnit(),
                    TargetCadence.BY_DATE);
            target.setValidity(target.getValidFrom(), due);
        }
        target.nextVersion();
        try {
            target = targets.saveAndFlush(target);
        } catch (OptimisticLockingFailureException e) {
            throw new TargetChangedException(null);
        }
        versions.save(DerivedTargetVersion.of(target, TargetOrigin.USER, clock.instant(), milestones));
        return read(userId, List.of(target), sections(userId)).getFirst();
    }

    /** Whether a target's key is a habit (FR-GOAL-01): {@code habit.<name>}. */
    public static boolean isHabit(String metric) {
        return metric != null && metric.startsWith(HABIT_PREFIX) && metric.length() > HABIT_PREFIX.length();
    }

    /** The start of a habit goal's key. */
    public static final String HABIT_PREFIX = "habit.";

    /**
     * One line per confirmed target that applies on the date, such as "Daily protein: at least 180 g
     * a day (from Nutrition)", for the coach's prompts (SPEC §6.3). Targets whose section is no
     * longer active are left out, as the section itself is.
     */
    @Transactional
    public List<String> confirmedLines(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        Map<UUID, SectionRef> sections = sections(userId);
        return confirmed(userId, date).stream()
                .filter(t -> sections.get(t.sectionId()).status() == SectionStatus.ACTIVE)
                .map(t -> t.summary() + " (from " + t.sectionTitle() + ")")
                .toList();
    }

    @Transactional
    public TargetsApi.Target get(UUID userId, UUID targetId) {
        rowLevelSecurity.bindUser(userId);
        return read(userId, List.of(load(userId, targetId)), sections(userId)).getFirst();
    }

    /** Adds a target of the user's own to a section. It starts confirmed. */
    @Transactional
    public TargetsApi.Target create(UUID userId, UUID sectionId, TargetsApi.CreateTargetRequest request) {
        rowLevelSecurity.bindUser(userId);
        SectionRef section = context.refBound(userId, sectionId);
        TargetProposal wanted = new TargetProposal(
                request.name().strip(),
                request.metric(),
                request.comparator(),
                request.value(),
                request.comparator() == TargetComparator.BETWEEN ? request.valueHigh() : null,
                request.unit() == null ? "" : request.unit().strip(),
                request.cadence(),
                request.validFrom(),
                request.validTo(),
                "");
        check(wanted);
        DerivedTarget target =
                insert(userId, section, wanted, TargetOrigin.USER, TargetStatus.CONFIRMED, TargetOrigin.USER);
        return read(userId, List.of(target), sections(userId)).getFirst();
    }

    /**
     * Adds a confirmed target from a profile data set (temporary testing tool, see {@code
     * app.relentless.dataset}). A confirmed target the section already has with the same name and
     * measure is left as it is, so loading the same data set twice adds nothing. For callers already
     * inside a transaction bound to the user.
     *
     * @return whether the target was added
     */
    public boolean importConfirmedBound(UUID userId, UUID sectionId, TargetProposal wanted, TargetOrigin origin) {
        check(wanted);
        boolean present = targets.findBySectionIdAndUserIdOrderByCreatedAtAscIdAsc(sectionId, userId).stream()
                .filter(t -> t.getStatus() == TargetStatus.CONFIRMED)
                .anyMatch(t -> plain(userId, t.getName(), t.isTextEncrypted()).equals(wanted.name())
                        && t.getMetric().equals(wanted.metric())
                        && t.getComparator() == wanted.comparator()
                        && t.getValue().compareTo(wanted.value()) == 0
                        && Objects.equals(normal(t.getValueHigh()), normal(wanted.valueHigh()))
                        && t.getCadence() == wanted.cadence());
        if (present) {
            return false;
        }
        insert(userId, context.refBound(userId, sectionId), wanted, origin, TargetStatus.CONFIRMED, origin);
        return true;
    }

    /** Edits a target, decides on it, or both, as a new version. */
    @Transactional
    public TargetsApi.Target update(UUID userId, UUID targetId, TargetsApi.UpdateTargetRequest request) {
        rowLevelSecurity.bindUser(userId);
        DerivedTarget target = load(userId, targetId);
        if (target.getVersion() != request.expectedVersion()) {
            throw new TargetChangedException(target.getVersion());
        }
        String name = plain(userId, target.getName(), target.isTextEncrypted());
        String rationale = plain(userId, target.getRationale(), target.isTextEncrypted());
        TargetComparator comparator = request.comparator() == null ? target.getComparator() : request.comparator();
        BigDecimal value = request.value() == null ? target.getValue() : request.value();
        BigDecimal high = comparator != TargetComparator.BETWEEN
                ? null
                : request.valueHigh() != null ? request.valueHigh() : target.getValueHigh();
        ContextApi.Validity validity = request.validity();
        TargetProposal wanted = new TargetProposal(
                request.name() == null ? name : request.name().strip(),
                request.metric() == null ? target.getMetric() : request.metric(),
                comparator,
                value,
                high,
                request.unit() == null ? target.getUnit() : request.unit().strip(),
                request.cadence() == null ? target.getCadence() : request.cadence(),
                validity == null ? target.getValidFrom() : validity.from(),
                validity == null ? target.getValidTo() : validity.to(),
                rationale);
        check(wanted);
        TargetStatus status = request.status() == null ? target.getStatus() : request.status();
        if (status == TargetStatus.PROPOSED && target.getStatus() != TargetStatus.PROPOSED) {
            throw Problems.badRequest("A target can't go back to being a proposal.");
        }

        boolean same = wanted.name().equals(name)
                && wanted.metric().equals(target.getMetric())
                && wanted.comparator() == target.getComparator()
                && wanted.value().compareTo(target.getValue()) == 0
                && Objects.equals(normal(wanted.valueHigh()), normal(target.getValueHigh()))
                && wanted.unit().equals(target.getUnit())
                && wanted.cadence() == target.getCadence()
                && Objects.equals(wanted.validFrom(), target.getValidFrom())
                && Objects.equals(wanted.validTo(), target.getValidTo())
                && status == target.getStatus();
        if (same) {
            return read(userId, List.of(target), sections(userId)).getFirst();
        }
        SectionRef section = context.refBound(userId, target.getSectionId());
        apply(target, section, wanted);
        target.setStatus(status);
        if (status == TargetStatus.CONFIRMED) {
            // Confirming it says it fits the section as it is now.
            target.setSourceVersion(section.version());
        }
        target.nextVersion();
        try {
            target = targets.saveAndFlush(target);
        } catch (OptimisticLockingFailureException e) {
            throw new TargetChangedException(null);
        }
        versions.save(DerivedTargetVersion.of(target, TargetOrigin.USER, clock.instant()));
        return read(userId, List.of(target), sections(userId)).getFirst();
    }

    /** Deletes a target and its history. Rejecting a proposal keeps it, so it isn't proposed again. */
    @Transactional
    public void delete(UUID userId, UUID targetId) {
        rowLevelSecurity.bindUser(userId);
        targets.delete(load(userId, targetId));
    }

    /** The target at every version, newest first. */
    @Transactional
    public TargetsApi.TargetVersionsResponse versions(UUID userId, UUID targetId) {
        rowLevelSecurity.bindUser(userId);
        DerivedTarget target = load(userId, targetId);
        List<DerivedTargetVersion> history = versions.findByTargetIdAndUserIdOrderByVersionDesc(targetId, userId);
        if (history.stream().anyMatch(DerivedTargetVersion::isTextEncrypted)) {
            auditSensitive(userId, target.getSectionId());
        }
        return new TargetsApi.TargetVersionsResponse(history.stream()
                .map(v -> {
                    String name = plain(userId, v.getName(), v.isTextEncrypted());
                    return new TargetsApi.TargetVersion(
                            v.getVersion(),
                            name,
                            v.getMetric(),
                            v.getComparator(),
                            v.getValue(),
                            v.getValueHigh(),
                            v.getUnit(),
                            v.getCadence(),
                            v.getValidFrom(),
                            v.getValidTo(),
                            v.getStatus(),
                            v.getChangedBy(),
                            v.getChangedAt(),
                            TargetWords.summary(
                                    name,
                                    v.getComparator(),
                                    v.getValue(),
                                    v.getValueHigh(),
                                    v.getUnit(),
                                    v.getCadence(),
                                    v.getValidTo()));
                })
                .toList());
    }

    /**
     * Asks Claude for the targets a section implies and adds them as proposals (FR-CTX-06). Not
     * transactional: Claude is called between two short transactions, so no connection is held
     * while it thinks.
     *
     * @return the section's targets afterwards, the new proposals among them
     */
    public TargetsApi.TargetsResponse propose(UUID userId, UUID sectionId) {
        Prepared prepared = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            context.requireHealthDataConsent(userId);
            SectionText section = context.textBound(userId, sectionId);
            if (section.bodyMd().isBlank()) {
                throw Problems.badRequest("Write something in the section first.");
            }
            List<String> existing = listBound(userId, sectionId, null).stream()
                    .map(t -> t.summary() + " [" + t.status().name().toLowerCase(java.util.Locale.ROOT) + "]")
                    .toList();
            return new Prepared(section, existing, today.dateBound(userId));
        });
        List<TargetProposal> proposals =
                proposer.propose(userId, prepared.section(), prepared.existing(), prepared.today());
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            addProposalsBound(userId, sectionId, proposals, TargetOrigin.COACH);
            return new TargetsApi.TargetsResponse(listBound(userId, sectionId, null));
        });
    }

    private record Prepared(SectionText section, List<String> existing, LocalDate today) {}

    /**
     * The coach's {@code propose_targets} tool (§6.4): targets Claude read from a section, added as
     * proposals for the user to confirm (FR-CTX-06).
     *
     * @param targets a JSON array of targets matching {@link TargetProposal#SCHEMA}
     * @return how many were added
     * @throws IllegalArgumentException when there's no section of that type
     */
    @Transactional
    public int proposeFromCoach(UUID userId, String sectionType, JsonNode targets) {
        rowLevelSecurity.bindUser(userId);
        context.requireHealthDataConsent(userId);
        SectionRef section = context.refsBound(userId).stream()
                .filter(s -> s.type().equals(sectionType))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("There's no section of type " + sectionType + "."));
        return addProposalsBound(userId, section.id(), TargetProposal.listFrom(targets), TargetOrigin.COACH);
    }

    /**
     * Adds proposals to a section, leaving out any the section already has in any status, and any
     * that don't hold together. For callers already inside a transaction bound to the user: the
     * interview, uploads, and the coach's {@code propose_targets} tool (§6.4).
     *
     * @return how many were added
     */
    public int addProposalsBound(UUID userId, UUID sectionId, List<TargetProposal> proposals, TargetOrigin origin) {
        SectionRef section = context.refBound(userId, sectionId);
        List<DerivedTarget> existing = targets.findBySectionIdAndUserIdOrderByCreatedAtAscIdAsc(sectionId, userId);
        // What the section's targets say now, and what they said before: a value the user edited
        // away from isn't proposed again.
        List<String> known =
                new ArrayList<>(existing.stream().map(this::identity).toList());
        Set<UUID> ids = existing.stream().map(DerivedTarget::getId).collect(Collectors.toSet());
        versions.findByUserIdOrderByTargetIdAscVersionAsc(userId).stream()
                .filter(v -> ids.contains(v.getTargetId()))
                .map(v -> identity(
                        v.getMetric(),
                        v.getComparator(),
                        v.getValue(),
                        v.getValueHigh(),
                        v.getCadence(),
                        v.getValidTo()))
                .forEach(known::add);
        long room = MAX_PER_SECTION - existing.size();
        int added = 0;
        for (TargetProposal proposal : proposals) {
            if (added >= room) {
                break;
            }
            try {
                check(proposal);
            } catch (ErrorResponseException e) {
                continue;
            }
            String identity = identity(proposal);
            if (known.contains(identity)) {
                continue;
            }
            insert(userId, section, proposal, origin, TargetStatus.PROPOSED, origin);
            known.add(identity);
            added++;
        }
        return added;
    }

    /** Everything for the data export, text in the clear, with each target's history. */
    @Transactional
    public List<ExportedTarget> export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Map<UUID, List<DerivedTargetVersion>> history =
                versions.findByUserIdOrderByTargetIdAscVersionAsc(userId).stream()
                        .collect(Collectors.groupingBy(DerivedTargetVersion::getTargetId));
        Map<UUID, SectionRef> sections = sections(userId);
        List<DerivedTarget> all = targets.findByUserIdOrderByCreatedAtAscIdAsc(userId);
        List<TargetsApi.Target> read = all.stream()
                .map(t -> toApi(userId, t, sections.get(t.getSectionId())))
                .toList();
        return read.stream()
                .map(t -> new ExportedTarget(
                        t,
                        history.getOrDefault(t.id(), List.of()).stream()
                                .map(v -> new ExportedTargetVersion(
                                        v.getVersion(),
                                        plain(userId, v.getName(), v.isTextEncrypted()),
                                        v.getStatus(),
                                        v.getChangedBy(),
                                        v.getChangedAt()))
                                .toList()))
                .toList();
    }

    public record ExportedTarget(TargetsApi.Target target, List<ExportedTargetVersion> versions) {}

    public record ExportedTargetVersion(
            int version, String name, TargetStatus status, TargetOrigin changedBy, java.time.Instant changedAt) {}

    private DerivedTarget insert(
            UUID userId,
            SectionRef section,
            TargetProposal wanted,
            TargetOrigin origin,
            TargetStatus status,
            TargetOrigin changedBy) {
        if (targets.countBySectionId(section.id()) >= MAX_PER_SECTION) {
            throw Problems.conflict("A section can have at most " + MAX_PER_SECTION + " targets.");
        }
        DerivedTarget target =
                new DerivedTarget(UUID.randomUUID(), userId, section.id(), origin, status, section.version());
        apply(target, section, wanted);
        target = targets.saveAndFlush(target);
        versions.save(DerivedTargetVersion.of(target, changedBy, clock.instant()));
        return target;
    }

    private void apply(DerivedTarget target, SectionRef section, TargetProposal wanted) {
        UUID userId = target.getUserId();
        boolean encrypt = section.sensitive();
        target.setText(
                encrypt ? cipher.encrypt(userId, TEXT_FIELD, wanted.name()) : wanted.name(),
                encrypt ? cipher.encrypt(userId, TEXT_FIELD, wanted.rationale()) : wanted.rationale(),
                encrypt);
        target.setMeasure(
                wanted.metric(),
                wanted.comparator(),
                wanted.value(),
                wanted.valueHigh(),
                wanted.unit(),
                wanted.cadence());
        target.setValidity(wanted.validFrom(), wanted.validTo());
    }

    private static void check(TargetProposal wanted) {
        if (wanted.name().isBlank()) {
            throw Problems.badRequest("A target needs a name.");
        }
        if (wanted.comparator() == TargetComparator.BETWEEN
                && (wanted.valueHigh() == null || wanted.valueHigh().compareTo(wanted.value()) < 0)) {
            throw Problems.badRequest("A range needs an upper figure at least as big as the lower one.");
        }
        if (wanted.validFrom() != null
                && wanted.validTo() != null
                && wanted.validFrom().isAfter(wanted.validTo())) {
            throw Problems.badRequest("The first day is after the last day.");
        }
        if (wanted.cadence() == TargetCadence.BY_DATE && wanted.validTo() == null) {
            throw Problems.badRequest("A target to reach by a date needs the date.");
        }
        if (wanted.cadence() == TargetCadence.MONTHLY
                && (wanted.metric() == null || !wanted.metric().startsWith("money."))) {
            throw Problems.badRequest("Only money goals run by the money month.");
        }
        if (wanted.value().abs().compareTo(new BigDecimal("1000000000")) >= 0) {
            throw Problems.badRequest("That figure is too big.");
        }
    }

    /** What makes two targets the same one, whatever their names. */
    private String identity(DerivedTarget t) {
        return identity(
                t.getMetric(), t.getComparator(), t.getValue(), t.getValueHigh(), t.getCadence(), t.getValidTo());
    }

    private static String identity(TargetProposal p) {
        return identity(p.metric(), p.comparator(), p.value(), p.valueHigh(), p.cadence(), p.validTo());
    }

    private static String identity(
            String metric,
            TargetComparator comparator,
            BigDecimal value,
            BigDecimal high,
            TargetCadence cadence,
            LocalDate validTo) {
        return metric + "|" + comparator + "|" + normal(value) + "|" + normal(high) + "|" + cadence + "|" + validTo;
    }

    private static String normal(BigDecimal value) {
        return value == null ? null : TargetWords.plain(value);
    }

    private List<TargetsApi.Target> read(UUID userId, List<DerivedTarget> found, Map<UUID, SectionRef> sections) {
        found.stream()
                .filter(DerivedTarget::isTextEncrypted)
                .map(DerivedTarget::getSectionId)
                .distinct()
                .forEach(sectionId -> auditSensitive(userId, sectionId));
        return found.stream()
                .map(t -> toApi(userId, t, sections.get(t.getSectionId())))
                .toList();
    }

    private TargetsApi.Target toApi(UUID userId, DerivedTarget t, SectionRef section) {
        // A name agrees with its target (FR-GOAL-04, D75).
        String name = TargetWords.agreeing(
                plain(userId, t.getName(), t.isTextEncrypted()), t.getComparator(), t.getValue(), t.getValueHigh());
        return new TargetsApi.Target(
                t.getId(),
                t.getSectionId(),
                section.type(),
                section.title(),
                name,
                t.getMetric(),
                t.getComparator(),
                t.getValue(),
                t.getValueHigh(),
                t.getUnit(),
                t.getCadence(),
                t.getValidFrom(),
                t.getValidTo(),
                plain(userId, t.getRationale(), t.isTextEncrypted()),
                t.getStatus(),
                t.getOrigin(),
                t.getVersion(),
                t.getSourceVersion() != section.version(),
                TargetWords.summary(
                        name,
                        t.getComparator(),
                        t.getValue(),
                        t.getValueHigh(),
                        t.getUnit(),
                        t.getCadence(),
                        t.getValidTo()),
                t.getUpdatedAt());
    }

    private Map<UUID, SectionRef> sections(UUID userId) {
        return context.refsBound(userId).stream()
                .collect(Collectors.toMap(
                        SectionRef::id, Function.identity(), (a, b) -> a, java.util.LinkedHashMap::new));
    }

    private DerivedTarget load(UUID userId, UUID targetId) {
        return targets.findByIdAndUserId(targetId, userId).orElseThrow(() -> Problems.notFound("No such target"));
    }

    private String plain(UUID userId, String stored, boolean encrypted) {
        return encrypted && !stored.isEmpty() ? cipher.decrypt(userId, TEXT_FIELD, stored) : stored;
    }

    private void auditSensitive(UUID userId, UUID sectionId) {
        audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_CONTEXT_READ, "context_section", sectionId);
    }

    /** The target has changed since the version the request started from: 409, nothing saved. */
    static class TargetChangedException extends ErrorResponseException {
        TargetChangedException(Integer currentVersion) {
            super(
                    HttpStatus.CONFLICT,
                    org.springframework.http.ProblemDetail.forStatusAndDetail(
                            HttpStatus.CONFLICT, "This target has changed since you opened it. Load it again."),
                    null);
            if (currentVersion != null) {
                getBody().setProperty("currentVersion", currentVersion);
            }
        }
    }
}
