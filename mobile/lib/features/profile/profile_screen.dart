import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';

/// Profile, opened from the avatar (SPEC §7.3): your coach, settings, data and
/// privacy, and usage. Each is a placeholder until its milestone.
class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = [
      (LucideIcons.sparkles, l10n.profileYourCoach, 'M3'),
      (LucideIcons.settings, l10n.profileSettings, 'M2'),
      (LucideIcons.shieldCheck, l10n.profileDataPrivacy, 'M2'),
      (LucideIcons.chartColumn, l10n.profileUsage, 'M8'),
    ];
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.profileTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final (index, (icon, title, milestone))
                      in rows.indexed) ...[
                    if (index > 0) const Divider(height: 1),
                    ListTile(
                      enabled: false,
                      leading: Icon(icon, color: TokenColors.textMuted),
                      title: Text(title, style: TokenText.title),
                      subtitle: Text(
                        l10n.comingIn(milestone),
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
