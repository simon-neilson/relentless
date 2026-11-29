import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'notification_gateway.dart';
import 'reminder_settings.dart';
import 'reminders.dart';

/// The reminders part of Settings (FR-NOT-01, FR-NOT-02, FR-SET-01): a switch
/// and a time for each reminder (morning briefing, evening nudge,
/// measurements, days with nothing logged), and whether notifications may
/// show details.
///
/// It also says so when Android is in the way: notifications not allowed, or
/// exact alarms not allowed, so reminders may run late.
class RemindersSection extends ConsumerWidget {
  const RemindersSection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final settings = ref.watch(reminderSettingsProvider);
    final permissions = ref.watch(reminderPermissionsProvider).value;
    final controller = ref.read(reminderSettingsProvider.notifier);
    final blocked = settings.anyEnabled && permissions?.notifications == false;
    final late =
        settings.anyEnabled &&
        permissions != null &&
        permissions.notifications &&
        !permissions.exactAlarms;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.settingsReminders),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              if (blocked) ...[
                ListTile(
                  leading: const Icon(
                    LucideIcons.bellOff,
                    color: TokenColors.statusWarning,
                  ),
                  title: Text(l10n.reminderNotificationsOff),
                  subtitle: Text(l10n.reminderNotificationsOffBody),
                  trailing: TextButton(
                    onPressed: () => _allowNotifications(context, ref),
                    child: Text(l10n.reminderNotificationsAllow),
                  ),
                ),
                const Divider(height: 1),
              ],
              SwitchListTile(
                value: settings.morningEnabled,
                onChanged: (on) => _switch(
                  context,
                  ref,
                  on,
                  () => controller.change(morningEnabled: on),
                ),
                secondary: const Icon(LucideIcons.sunrise),
                title: Text(l10n.reminderMorning),
                subtitle: Text(l10n.reminderMorningBody),
              ),
              if (settings.morningEnabled)
                _TimeTile(
                  key: const ValueKey('reminders.morning.time'),
                  minuteOfDay: settings.morningMinute,
                  helpText: l10n.reminderMorningTimeHelp,
                  onChanged: (minute) => _save(
                    context,
                    () => controller.change(morningMinute: minute),
                  ),
                ),
              const Divider(height: 1),
              SwitchListTile(
                value: settings.eveningEnabled,
                onChanged: (on) => _switch(
                  context,
                  ref,
                  on,
                  () => controller.change(eveningEnabled: on),
                ),
                secondary: const Icon(LucideIcons.moon),
                title: Text(l10n.reminderEvening),
                subtitle: Text(l10n.reminderEveningBody),
              ),
              if (settings.eveningEnabled)
                _TimeTile(
                  key: const ValueKey('reminders.evening.time'),
                  minuteOfDay: settings.eveningMinute,
                  helpText: l10n.reminderEveningTimeHelp,
                  onChanged: (minute) => _save(
                    context,
                    () => controller.change(eveningMinute: minute),
                  ),
                ),
              const Divider(height: 1),
              SwitchListTile(
                value: settings.measurementsEnabled,
                onChanged: (on) => _switch(
                  context,
                  ref,
                  on,
                  () => controller.change(measurementsEnabled: on),
                ),
                secondary: const Icon(LucideIcons.ruler),
                title: Text(l10n.reminderMeasurements),
                subtitle: Text(l10n.reminderMeasurementsBody),
              ),
              if (settings.measurementsEnabled)
                _TimeTile(
                  key: const ValueKey('reminders.measurements.time'),
                  minuteOfDay: settings.measurementsMinute,
                  helpText: l10n.reminderMeasurementsTimeHelp,
                  onChanged: (minute) => _save(
                    context,
                    () => controller.change(measurementsMinute: minute),
                  ),
                ),
              const Divider(height: 1),
              SwitchListTile(
                value: settings.unloggedEnabled,
                onChanged: (on) => _switch(
                  context,
                  ref,
                  on,
                  () => controller.change(unloggedEnabled: on),
                ),
                secondary: const Icon(LucideIcons.calendarX),
                title: Text(l10n.reminderUnlogged),
                subtitle: Text(l10n.reminderUnloggedBody),
              ),
              if (settings.unloggedEnabled)
                _TimeTile(
                  key: const ValueKey('reminders.unlogged.time'),
                  minuteOfDay: settings.unloggedMinute,
                  helpText: l10n.reminderUnloggedTimeHelp,
                  onChanged: (minute) => _save(
                    context,
                    () => controller.change(unloggedMinute: minute),
                  ),
                ),
              const Divider(height: 1),
              SwitchListTile(
                value: settings.lockScreenDetails,
                onChanged: (on) => _save(
                  context,
                  () => controller.change(lockScreenDetails: on),
                ),
                secondary: const Icon(LucideIcons.eye),
                title: Text(l10n.reminderLockScreenDetails),
                subtitle: Text(l10n.reminderLockScreenDetailsBody),
              ),
              if (late) ...[
                const Divider(height: 1),
                ListTile(
                  leading: const Icon(LucideIcons.alarmClock),
                  title: Text(l10n.reminderExact),
                  subtitle: Text(l10n.reminderExactBody),
                  trailing: const Icon(LucideIcons.chevronRight),
                  // Android's own screen. The answer is read when the app
                  // comes back.
                  onTap: () => ref
                      .read(notificationGatewayProvider)
                      .requestExactAlarms(),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }

  /// Saves a reminder's switch. Turning one on is the moment to ask for the
  /// notification permission, if the app doesn't have it.
  Future<void> _switch(
    BuildContext context,
    WidgetRef ref,
    bool on,
    Future<void> Function() change,
  ) async {
    await _save(context, change);
    if (!on || !context.mounted) return;
    final permissions = await ref.read(reminderPermissionsProvider.future);
    if (permissions.notifications || !context.mounted) return;
    await _allowNotifications(context, ref);
  }

  Future<void> _allowNotifications(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final gateway = ref.read(notificationGatewayProvider);
    if (await ref.read(remindersProvider).requestNotifications()) return;
    // Refused, or Android has stopped showing its prompt. Its settings are
    // the only way left.
    messenger.showSnackBar(
      SnackBar(
        content: Text(l10n.reminderNotificationsDenied),
        action: SnackBarAction(
          label: l10n.reminderOpenSettings,
          onPressed: gateway.openNotificationSettings,
        ),
      ),
    );
  }

  Future<void> _save(
    BuildContext context,
    Future<void> Function() change,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await change();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

/// A reminder's time, in the phone's 12 or 24-hour format. Tapping it opens
/// the time picker.
class _TimeTile extends StatelessWidget {
  const _TimeTile({
    super.key,
    required this.minuteOfDay,
    required this.helpText,
    required this.onChanged,
  });

  final int minuteOfDay;
  final String helpText;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final time = TimeOfDay(hour: minuteOfDay ~/ 60, minute: minuteOfDay % 60);
    return ListTile(
      leading: const Icon(LucideIcons.clock),
      title: Text(l10n.reminderTime),
      trailing: Text(
        time.format(context),
        style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
      ),
      onTap: () async {
        final chosen = await showTimePicker(
          context: context,
          initialTime: time,
          helpText: helpText,
        );
        if (chosen == null || chosen == time) return;
        onChanged(chosen.hour * 60 + chosen.minute);
      },
    );
  }
}
