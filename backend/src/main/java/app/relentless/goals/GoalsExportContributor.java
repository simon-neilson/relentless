package app.relentless.goals;

import app.relentless.privacy.ExportContributor;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports habit ticks, Today's layout, milestones and paused goals. The goals themselves are in the targets section. */
@Component
@Order(49)
class GoalsExportContributor implements ExportContributor {

    private final HabitTicks ticks;
    private final TodayLayouts layouts;
    private final MilestoneStore milestones;
    private final GoalPauses pauses;

    GoalsExportContributor(HabitTicks ticks, TodayLayouts layouts, MilestoneStore milestones, GoalPauses pauses) {
        this.ticks = ticks;
        this.layouts = layouts;
        this.milestones = milestones;
        this.pauses = pauses;
    }

    @Override
    public String section() {
        return "goals";
    }

    @Override
    public Exported export(UUID userId) {
        return new Exported(ticks.all(userId), layouts.getBound(userId), milestones.export(userId), pauses.all(userId));
    }

    record Exported(
            List<HabitTicks.ExportedTick> habitTicks,
            GoalsApi.TodayLayout todayLayout,
            List<MilestoneStore.Stored> milestones,
            Map<UUID, LocalDate> pausedGoals) {}
}
