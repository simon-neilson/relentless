import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../train/watch_settings.dart';
import 'lifts_in_menu.dart';

/// Setup's **Log sets from your watch** (FR-ACC-10, D81): on Connect your
/// watch and phone, while something in the menu records sets of weight and
/// reps and the phone has a paired watch without the watch app. Opens
/// Settings → Watch, which explains installing it (FR-WATCH-01).
class SetupWatchCard extends ConsumerWidget {
  const SetupWatchCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final watch = ref.watch(watchStatusProvider).value;
    if (watch == null ||
        !watch.paired ||
        watch.installed ||
        !ref.watch(liftsInMenuProvider)) {
      return const SizedBox.shrink();
    }
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s16),
      child: GlassCard(
        hero: true,
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Icon(LucideIcons.watch, color: TokenColors.accentLight),
            const SizedBox(width: TokenSpace.s12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.setupWatchTitle, style: TokenText.title),
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    l10n.setupWatchBody,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  TextButton(
                    key: const ValueKey('setupWatch'),
                    onPressed: () => context.push(AppRoutes.watchSettings),
                    child: Text(l10n.setupWatchOpen),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
