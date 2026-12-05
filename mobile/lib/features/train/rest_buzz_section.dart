import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../settings/structure/setting_anchor.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'rest_alerts.dart';
import 'rest_buzz.dart';

/// The training part of Settings (FR-TRN-10): whether the phone vibrates when
/// a rest ends, and the pattern, each one felt when tapped.
class RestBuzzSection extends ConsumerWidget {
  const RestBuzzSection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final settings = ref.watch(restBuzzProvider);
    final controller = ref.read(restBuzzProvider.notifier);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.settingsTraining),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              SettingAnchor(
                id: 'restVibrate',
                child: SwitchListTile(
                  value: settings.vibrate,
                  onChanged: (on) {
                    if (on) {
                      ref.read(restAlertsProvider).preview(settings.pattern);
                    }
                    controller.setVibrate(on);
                  },
                  secondary: Icon(
                    settings.vibrate
                        ? LucideIcons.vibrate
                        : LucideIcons.vibrateOff,
                  ),
                  title: Text(l10n.settingsRestVibrate),
                  subtitle: Text(l10n.settingsRestVibrateBody),
                ),
              ),
              if (settings.vibrate) ...[
                const Divider(height: 1),
                SettingAnchor(
                  id: 'restBuzz',
                  child: ListTile(
                    leading: const Icon(LucideIcons.audioWaveform),
                    title: Text(l10n.settingsRestBuzz),
                    trailing: Text(
                      l10n.restBuzzName(settings.pattern.name),
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.accentLight,
                      ),
                    ),
                    onTap: () => _choose(context),
                  ),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }

  /// A sheet of the patterns. Tapping one plays it and picks it, and the
  /// sheet stays open so the others can be tried.
  Future<void> _choose(BuildContext context) => showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (context) => SafeArea(
      child: Consumer(
        builder: (context, ref, _) {
          final l10n = AppLocalizations.of(context);
          final current = ref.watch(restBuzzProvider).pattern;
          return ListView(
            shrinkWrap: true,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  TokenSpace.s16,
                  TokenSpace.s16,
                  TokenSpace.s16,
                  TokenSpace.s8,
                ),
                child: Text(
                  // With the phone locked, iOS plays its own vibration
                  // (FR-IOS-05).
                  defaultTargetPlatform == TargetPlatform.iOS
                      ? l10n.settingsRestBuzzHintIphone
                      : l10n.settingsRestBuzzHint,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
              for (final pattern in RestBuzz.values)
                ListTile(
                  title: Text(l10n.restBuzzName(pattern.name)),
                  subtitle: Text(l10n.restBuzzDescription(pattern.name)),
                  trailing: pattern == current
                      ? const Icon(
                          LucideIcons.check,
                          color: TokenColors.accentLight,
                        )
                      : null,
                  selected: pattern == current,
                  onTap: () {
                    ref.read(restAlertsProvider).preview(pattern);
                    ref.read(restBuzzProvider.notifier).setPattern(pattern);
                  },
                ),
            ],
          );
        },
      ),
    ),
  );
}
