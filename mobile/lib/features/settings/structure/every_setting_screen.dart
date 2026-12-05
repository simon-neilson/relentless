import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import 'catalog_settings.dart';
import 'category_screen.dart';
import 'settings_places.dart';
import '../../../ui/slow_load_note.dart';

/// Help & advanced → Every setting (FR-SET-09): the engine's own settings,
/// by category, each opening the sheet built from its definition. Shown
/// with Show advanced tools on (FR-SET-06).
class EverySettingScreen extends ConsumerWidget {
  const EverySettingScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final all = ref.watch(catalogSettingsProvider);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.settingsEverySetting),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (all) {
            AsyncData(:final value) => [
              Text(
                l10n.settingsEverySettingIntro,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              for (final category in settingsCategories)
                if (advancedSettings(value)
                        .where((s) => s.category == category.id)
                        .toList()
                    case final settings when settings.isNotEmpty) ...[
                  const SizedBox(height: TokenSpace.s24),
                  SectionLabel(category.title(l10n)),
                  const SizedBox(height: TokenSpace.s8),
                  GlassCard(
                    padding: EdgeInsets.zero,
                    child: Column(
                      children: [
                        for (final (i, setting) in settings.indexed) ...[
                          if (i > 0) const Divider(height: 1),
                          SettingRow(setting: setting),
                        ],
                      ],
                    ),
                  ),
                ],
            ],
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(catalogSettingsProvider),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const LoadingCentre()],
          },
        ),
      ),
    );
  }
}
