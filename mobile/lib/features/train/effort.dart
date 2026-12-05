import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/segmented.dart';

/// How a set's effort is entered and shown (FR-TRN-12): as RPE, or as reps in
/// reserve. One measure either way, stored as RPE: RIR 2 is RPE 8.
enum EffortScale {
  rpe,
  rir;

  static EffortScale parse(Object? value) =>
      value == 'rir' ? EffortScale.rir : EffortScale.rpe;

  /// The values offered: RPE 6 to 10 in halves, or 0 to 5 reps left.
  List<num> get choices => switch (this) {
    EffortScale.rpe => const [6, 6.5, 7, 7.5, 8, 8.5, 9, 9.5, 10],
    EffortScale.rir => const [5, 4, 3, 2, 1, 0],
  };

  /// The RPE stored for [value] on this scale.
  num toRpe(num value) => switch (this) {
    EffortScale.rpe => value,
    EffortScale.rir => 10 - value,
  };

  /// [rpe] on this scale.
  num fromRpe(num rpe) => switch (this) {
    EffortScale.rpe => rpe,
    EffortScale.rir => 10 - rpe,
  };
}

/// Effort as it reads beside a set's figures: "@ 8" or "2 RIR".
abstract final class Effort {
  static String number(num n) {
    final whole = n == n.roundToDouble();
    return whole ? '${n.round()}' : n.toStringAsFixed(1);
  }

  /// [rpe] on [scale], or null when there's none.
  static String? label(AppLocalizations l10n, EffortScale scale, num? rpe) {
    if (rpe == null) return null;
    final value = number(scale.fromRpe(rpe));
    return switch (scale) {
      EffortScale.rpe => l10n.trainEffortRpeShort(value),
      EffortScale.rir => l10n.trainEffortRirShort(value),
    };
  }

  /// [figures] with the effort after them: "100 × 8 @ 8".
  static String withFigures(
    AppLocalizations l10n,
    EffortScale scale,
    String figures,
    num? rpe,
  ) {
    final effort = label(l10n, scale, rpe);
    return effort == null ? figures : '$figures · $effort';
  }
}

/// The account's `training.effortScale`, shared by the phone and the web. The
/// phone keeps a copy so a session in a gym with no signal shows it right.
final effortScaleProvider =
    NotifierProvider<EffortScaleController, EffortScale>(
      EffortScaleController.new,
    );

class EffortScaleController extends Notifier<EffortScale> {
  static const key = 'training.effortScale';

  @override
  EffortScale build() {
    try {
      return EffortScale.parse(
        ref.read(deviceStoreProvider).getString(DeviceKeys.effortScale),
      );
    } on Object {
      return EffortScale.rpe;
    }
  }

  /// Fetches the setting from the server.
  Future<void> sync() async {
    await _save(await ref.read(apiProvider).settings.getSettings());
  }

  /// Chooses the scale for the account. Kept on the phone if the server
  /// can't be reached, and sent with the next sync.
  Future<void> set(EffortScale scale) async {
    if (scale == state) return;
    state = scale;
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.effortScale, scale.name);
    try {
      await _save(
        await ref
            .read(apiProvider)
            .settings
            .patchSettings(body: {key: JsonNode(scale.name)}),
      );
    } on Object {
      // The phone's choice stands; the picker still works offline.
    }
  }

  Future<void> _save(SettingsResponse response) async {
    final value = response.settings
        ?.where((setting) => setting.key == key)
        .firstOrNull
        ?.value;
    final scale = value is String ? EffortScale.parse(value) : state;
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.effortScale, scale.name);
    state = scale;
  }
}

/// What came of the effort picker: a new RPE, or cleared.
typedef EffortPick = ({num? rpe});

/// Opens the effort picker for a set whose effort is [rpe]. Null when it was
/// closed without a choice; `(rpe: null)` when it was cleared.
Future<EffortPick?> pickEffort(BuildContext context, {num? rpe}) =>
    showAppSheet<EffortPick>(
      context: context,
      isScrollControlled: true,
      builder: (_) => _EffortSheet(rpe: rpe),
    );

class _EffortSheet extends ConsumerWidget {
  const _EffortSheet({this.rpe});

  final num? rpe;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final scale = ref.watch(effortScaleProvider);
    final selected = rpe == null ? null : scale.fromRpe(rpe!);
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s8,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Semantics(
              header: true,
              child: Text(l10n.trainEffortTitle, style: TokenText.title),
            ),
            const SizedBox(height: TokenSpace.s4),
            Text(
              scale == EffortScale.rpe
                  ? l10n.trainEffortRpeHint
                  : l10n.trainEffortRirHint,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s12),
            Segmented<EffortScale>(
              semanticLabel: l10n.trainEffortScale,
              segments: [
                (EffortScale.rpe, l10n.trainEffortRpe),
                (EffortScale.rir, l10n.trainEffortRir),
              ],
              selected: scale,
              onSelected: (s) => ref.read(effortScaleProvider.notifier).set(s),
            ),
            const SizedBox(height: TokenSpace.s16),
            Wrap(
              spacing: TokenSpace.s8,
              runSpacing: TokenSpace.s8,
              children: [
                for (final value in scale.choices)
                  ChoiceChip(
                    key: ValueKey(
                      'effort-${scale.name}-${Effort.number(value)}',
                    ),
                    label: Text(Effort.number(value)),
                    selected: selected == value,
                    onSelected: (_) {
                      HapticFeedback.selectionClick();
                      Navigator.of(context).pop((rpe: scale.toRpe(value)));
                    },
                  ),
              ],
            ),
            if (rpe != null) ...[
              const SizedBox(height: TokenSpace.s12),
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton(
                  onPressed: () => Navigator.of(context).pop((rpe: null)),
                  child: Text(l10n.trainEffortClear),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// A small chip for a set's effort: "Effort" until one is given, then "@ 8"
/// or "2 RIR". Tapping it opens the picker.
class EffortChip extends ConsumerWidget {
  const EffortChip({super.key, required this.rpe, required this.onChanged});

  final num? rpe;
  final ValueChanged<num?> onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final scale = ref.watch(effortScaleProvider);
    final label = Effort.label(l10n, scale, rpe);
    return ActionChip(
      key: const ValueKey('trainEffort'),
      label: Text(label ?? l10n.trainEffort),
      tooltip: l10n.trainEffortTitle,
      visualDensity: VisualDensity.compact,
      labelPadding: const EdgeInsets.symmetric(horizontal: 2),
      labelStyle: label == null
          ? TokenText.bodyS.copyWith(color: TokenColors.textMuted)
          : null,
      onPressed: () async {
        final picked = await pickEffort(context, rpe: rpe);
        if (picked != null) onChanged(picked.rpe);
      },
    );
  }
}
