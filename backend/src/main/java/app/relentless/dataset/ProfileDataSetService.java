package app.relentless.dataset;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextService;
import app.relentless.context.CoverageApi;
import app.relentless.context.CoverageService;
import app.relentless.context.CoverageStatus;
import app.relentless.context.interview.InterviewService;
import app.relentless.context.interview.InterviewState;
import app.relentless.context.targets.TargetProposal;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetStatus;
import app.relentless.context.targets.TargetsApi;
import app.relentless.dataset.ProfileDataSet.DataSetChecklistItem;
import app.relentless.dataset.ProfileDataSet.DataSetCoverage;
import app.relentless.dataset.ProfileDataSet.DataSetImportResult;
import app.relentless.dataset.ProfileDataSet.DataSetInterview;
import app.relentless.dataset.ProfileDataSet.DataSetProfile;
import app.relentless.dataset.ProfileDataSet.DataSetSection;
import app.relentless.dataset.ProfileDataSet.DataSetTarget;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.ProfileResponse;
import app.relentless.user.ProfileService;
import app.relentless.user.UpdateProfileRequest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saves a person's profile data set and loads one into an account (temporary testing tool, feedback
 * item O3). Both work on the signed-in account only, so a file can only be loaded into an account
 * its holder can sign in to.
 *
 * <p>Loading adds to what the account has: each section of the file replaces the text of the
 * account's section of the same type, as a new version, so the account's history keeps what was
 * there. Loading the same file twice changes nothing the second time.
 */
@Service
public class ProfileDataSetService {

    /** What a data set file says it is, for one made in code (the demo accounts, FR-ACC-12). */
    public static final String FILE_KIND = DataSetMigrations.KIND;

    /** The format a data set made in code is in. */
    public static final int FILE_VERSION = DataSetMigrations.CURRENT;

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};

    private final ProfileService profiles;
    private final ContextService context;
    private final CoverageService coverage;
    private final TargetService targets;
    private final InterviewService interviews;
    private final DataSetMigrations migrations;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final JsonMapper json;
    private final Clock clock;

    ProfileDataSetService(
            ProfileService profiles,
            ContextService context,
            CoverageService coverage,
            TargetService targets,
            InterviewService interviews,
            DataSetMigrations migrations,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            JsonMapper json,
            Clock clock) {
        this.profiles = profiles;
        this.context = context;
        this.coverage = coverage;
        this.targets = targets;
        this.interviews = interviews;
        this.migrations = migrations;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** The signed-in person's data set, with sensitive text in the clear: it's their own copy. */
    @Transactional
    public ProfileDataSet export(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        ProfileResponse profile = profiles.get(userId);
        Map<UUID, CoverageApi.SectionCoverage> coverageBySection = coverage.export(userId).sections().stream()
                .collect(Collectors.toMap(CoverageApi.SectionCoverage::sectionId, Function.identity()));
        Map<UUID, List<TargetsApi.Target>> targetsBySection =
                targets.listBound(userId, null, TargetStatus.CONFIRMED).stream()
                        .collect(Collectors.groupingBy(TargetsApi.Target::sectionId));
        Map<UUID, List<InterviewService.ExportedInterview>> interviewsBySection = interviews.export(userId).stream()
                .collect(Collectors.groupingBy(InterviewService.ExportedInterview::sectionId));

        List<DataSetSection> sections = new ArrayList<>();
        for (ContextService.ExportedSection exported : context.export(userId)) {
            var section = exported.section();
            List<CoverageApi.CoverageItem> items = coverageBySection.containsKey(section.id())
                    ? coverageBySection.get(section.id()).items()
                    : List.of();
            sections.add(new DataSetSection(
                    section.type(),
                    section.title(),
                    section.bodyMd(),
                    section.status(),
                    section.validFrom(),
                    section.validTo(),
                    section.taskScope(),
                    items.stream()
                            .filter(CoverageApi.CoverageItem::custom)
                            .map(i -> new DataSetChecklistItem(
                                    i.key(), i.label(), i.hint(), i.importance(), i.reviewIntervalDays()))
                            .toList(),
                    items.stream()
                            .filter(i -> i.status() != CoverageStatus.NOT_COVERED)
                            .map(i -> new DataSetCoverage(i.key(), i.status(), i.note()))
                            .toList(),
                    targetsBySection.getOrDefault(section.id(), List.of()).stream()
                            .map(t -> new DataSetTarget(
                                    t.name(),
                                    t.metric(),
                                    t.comparator(),
                                    t.value(),
                                    t.valueHigh(),
                                    t.unit(),
                                    t.cadence(),
                                    t.validFrom(),
                                    t.validTo(),
                                    t.rationale(),
                                    t.origin()))
                            .toList(),
                    interviewsBySection.getOrDefault(section.id(), List.of()).stream()
                            .map(i -> new DataSetInterview(
                                    i.id(),
                                    i.status(),
                                    i.focusItemKey(),
                                    json.convertValue(i.state(), MAP),
                                    i.startedAt()))
                            .toList()));
        }
        audit.record(userId, AuditActor.USER, AuditAction.EXPORT_CREATED, "profile_dataset", null);
        return new ProfileDataSet(
                DataSetMigrations.KIND,
                migrations.current(),
                clock.instant(),
                new DataSetProfile(
                        profile.preferredName(),
                        profile.timezone(),
                        profile.units(),
                        profile.weekStart(),
                        profile.dob(),
                        profile.sex(),
                        profile.heightCm(),
                        profile.gymWeightUnit(),
                        profile.bodyWeightUnit()),
                sections);
    }

    /** Loads a data set, of this format or an older one, into the signed-in account. */
    @Transactional
    public DataSetImportResult load(UUID userId, JsonNode file) {
        rowLevelSecurity.bindUser(userId);
        DataSetMigrations.Upgraded upgraded = migrations.upgrade(file);
        ProfileDataSet set;
        try {
            set = json.treeToValue(upgraded.node(), ProfileDataSet.class);
        } catch (JacksonException e) {
            throw Problems.badRequest("That data set is damaged and can't be read.");
        }
        context.requireHealthDataConsent(userId);

        if (set.profile() != null) {
            DataSetProfile p = set.profile();
            profiles.update(
                    userId,
                    new UpdateProfileRequest(
                            p.preferredName(),
                            p.timezone(),
                            p.units(),
                            p.gymWeightUnit(),
                            p.bodyWeightUnit(),
                            p.weekStart(),
                            p.dob(),
                            p.sex(),
                            p.heightCm()));
        }

        List<String> notes = new ArrayList<>();
        int sections = 0;
        int ownItems = 0;
        int coverageItems = 0;
        int targetCount = 0;
        int interviewCount = 0;
        for (DataSetSection section : orEmpty(set.sections())) {
            if (section.type() == null || section.title() == null || section.status() == null) {
                throw Problems.badRequest("That data set is damaged: a section has no type, title or status.");
            }
            UUID sectionId = context.importSectionBound(
                    userId,
                    section.type(),
                    section.title(),
                    section.bodyMd() == null ? "" : section.bodyMd(),
                    section.status(),
                    section.validFrom(),
                    section.validTo(),
                    orEmpty(section.taskScope()));
            sections++;
            for (DataSetChecklistItem item : orEmpty(section.ownItems())) {
                if (coverage.importOwnItemBound(
                        userId,
                        sectionId,
                        item.key(),
                        item.label(),
                        item.hint(),
                        item.importance(),
                        item.reviewIntervalDays())) {
                    ownItems++;
                }
            }
            for (DataSetCoverage item : orEmpty(section.coverage())) {
                if (coverage.setItemBound(userId, sectionId, item.itemKey(), item.status(), orBlank(item.note()))) {
                    coverageItems++;
                } else {
                    notes.add(section.title() + ": the checklist no longer has \"" + item.itemKey() + "\".");
                }
            }
            for (DataSetTarget t : orEmpty(section.targets())) {
                TargetProposal wanted = new TargetProposal(
                        t.name(),
                        t.metric(),
                        t.comparator(),
                        t.value(),
                        t.valueHigh(),
                        orBlank(t.unit()),
                        t.cadence(),
                        t.validFrom(),
                        t.validTo(),
                        orBlank(t.rationale()));
                if (targets.importConfirmedBound(userId, sectionId, wanted, t.origin())) {
                    targetCount++;
                }
            }
            for (DataSetInterview interview : orEmpty(section.interviews())) {
                InterviewState state;
                try {
                    state = interview.state() == null
                            ? null
                            : json.convertValue(interview.state(), InterviewState.class);
                } catch (JacksonException e) {
                    notes.add(section.title() + ": an interview couldn't be read and was left out.");
                    continue;
                }
                if (interviews.importBound(
                        userId, sectionId, interview.id(), interview.status(), interview.focusItemKey(), state)) {
                    interviewCount++;
                }
            }
        }
        audit.record(userId, AuditActor.USER, AuditAction.DATASET_IMPORTED, "profile_dataset", null);
        return new DataSetImportResult(
                migrations.current(),
                upgraded.migrated() ? upgraded.from() : null,
                sections,
                ownItems,
                coverageItems,
                targetCount,
                interviewCount,
                notes);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String orBlank(String text) {
        return text == null ? "" : text;
    }
}
