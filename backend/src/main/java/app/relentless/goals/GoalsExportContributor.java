package app.relentless.goals;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports habit ticks and Today's layout. The goals themselves are in the targets section. */
@Component
@Order(49)
class GoalsExportContributor implements ExportContributor {

    private final HabitTicks ticks;
    private final TodayLayouts layouts;
    private final MilestoneStore milestones;

    GoalsExportContributor(HabitTicks ticks, TodayLayouts layouts, MilestoneStore milestones) {
        this.ticks = ticks;
        this.layouts = layouts;
        this.milestones = milestones;
    }

    @Override
    public String section() {
        return "goals";
    }

    @Override
    public Exported export(UUID userId) {
        return new Exported(ticks.all(userId), layouts.getBound(userId), milestones.export(userId));
    }

    record Exported(
            List<HabitTicks.ExportedTick> habitTicks,
            GoalsApi.TodayLayout todayLayout,
            List<MilestoneStore.Stored> milestones) {}
}
