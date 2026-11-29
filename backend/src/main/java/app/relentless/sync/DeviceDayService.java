package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import app.relentless.sync.OverlapRules.ActiveKcalSource;
import app.relentless.sync.OverlapRules.Effective;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceOverrides;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.LoggedDay;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A day's effective steps and active calories, with device data, manual logging and overrides
 * combined by the overlap rules (FR-DEV-06, FR-HIST-04). For the engine and Today (M6): they use the
 * effective value, never the raw device or logged one.
 */
@Service
public class DeviceDayService {

    private final EntryReader entries;
    private final DeviceOverrides overrides;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;

    DeviceDayService(
            EntryReader entries,
            DeviceOverrides overrides,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity) {
        this.entries = entries;
        this.overrides = overrides;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional(readOnly = true)
    public EffectiveDay effective(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        DeviceDay device = entries.deviceDay(userId, date).orElse(null);
        LoggedDay logged = entries.loggedDay(userId, date);
        ActiveKcalSource source = ActiveKcalSource.fromSetting(
                settings.value(userId, "activity.activeKcalSource").stringValue());
        Effective steps = OverlapRules.steps(
                device == null ? null : device.steps(),
                logged.steps(),
                overrides.find(userId, date, "steps").orElse(null));
        Effective activeKcal = OverlapRules.activeKcal(
                source,
                device == null ? null : device.activeKcal(),
                logged.activeKcal(),
                overrides.find(userId, date, "activeKcal").orElse(null));
        return new EffectiveDay(date, steps, activeKcal, source);
    }

    /** @param activeKcalSource the setting that chose the active-calorie source */
    public record EffectiveDay(
            LocalDate date, Effective steps, Effective activeKcal, ActiveKcalSource activeKcalSource) {}
}
