import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/generated/relentless_api.dart';
import '../../../api/api_providers.dart';
import '../../log/log_settings.dart';
import '../../today/metric_tiles.dart';
import '../../train/auto_adjust.dart';
import '../../train/effort.dart';
import '../../train/plate_settings.dart';
import '../../train/training_providers.dart';
import '../../train/watch_link.dart';

/// Every setting in the server's list (FR-SET-02), each with its title,
/// category and level (FR-SET-08 to FR-SET-10). Search and each category's
/// More section read it, so a new setting shows up in both by itself.
final catalogSettingsProvider = FutureProvider.autoDispose<List<SettingValue>>(
  (ref) async =>
      (await ref.watch(apiProvider).settings.getSettings()).settings ??
      const [],
  retry: (_, _) => null,
);

/// Whether this setting means something on the phone.
bool onPhone(SettingValue setting) =>
    setting.clients == null ||
    setting.clients!.isEmpty ||
    setting.clients!.contains(SettingValueClientsItem.phone);

/// Whether this setting is everyone's, rather than one of the engine's own.
bool everyday(SettingValue setting) =>
    setting.level == SettingValueLevel.everyday;

/// The phone's everyday settings with no control of their own, in this
/// category: what its page lists under More (FR-SET-09).
List<SettingValue> moreSettings(
  List<SettingValue> all,
  SettingValueCategory category,
) => [
  for (final s in all)
    if (s.category == category && everyday(s) && onPhone(s) && s.home == null)
      s,
];

/// The phone's advanced settings, for Every setting (FR-SET-06, FR-SET-09).
List<SettingValue> advancedSettings(List<SettingValue> all) => [
  for (final s in all)
    if (!everyday(s) && onPhone(s)) s,
];

/// Saves several settings at once, then refreshes the phone's copies of them.
Future<void> saveSettings(WidgetRef ref, Map<String, JsonNode> body) async {
  await ref.read(apiProvider).settings.patchSettings(body: body);
  refreshSettingCopies(ref);
}

/// Refreshes the phone's own copies of settings after one changes from a
/// generated sheet, so the screens that use them follow at once.
void refreshSettingCopies(WidgetRef ref) {
  ref
    ..invalidate(catalogSettingsProvider)
    ..invalidate(trainingSettingsProvider)
    ..invalidate(logSettingsProvider)
    ..invalidate(plateSettingsProvider)
    ..invalidate(weeklyActiveMinutesProvider);
  ref.read(effortScaleProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(autoAdjustProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(watchEnabledProvider.notifier).sync().catchError((_) {}).ignore();
}
