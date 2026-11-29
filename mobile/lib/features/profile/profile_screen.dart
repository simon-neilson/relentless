import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';

/// Profile, opened from the avatar (SPEC §7.3): your details, your coach,
/// settings, data and privacy, and usage. Some are placeholders until their
/// milestones.
class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // Each row opens its screen, or says which milestone builds it.
    final rows = <(IconData, String, {String? route, String? milestone})>[
      (
        LucideIcons.userRound,
        l10n.profileYourDetails,
        route: AppRoutes.profileDetails,
        milestone: null,
      ),
      (
        LucideIcons.sparkles,
        l10n.profileYourCoach,
        route: AppRoutes.yourCoach,
        milestone: null,
      ),
      (
        LucideIcons.settings,
        l10n.profileSettingsTitle,
        route: AppRoutes.settings,
        milestone: null,
      ),
      (
        LucideIcons.shieldCheck,
        l10n.profileDataPrivacy,
        route: AppRoutes.dataPrivacy,
        milestone: null,
      ),
      (
        LucideIcons.chartColumn,
        l10n.profileUsage,
        route: null,
        milestone: 'M8',
      ),
      (
        LucideIcons.heartPulse,
        l10n.profileHealthConnectProbe,
        route: AppRoutes.healthConnectProbe,
        milestone: null,
      ),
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
                  for (final (index, (icon, title, :route, :milestone))
                      in rows.indexed) ...[
                    if (index > 0) const Divider(height: 1),
                    ListTile(
                      enabled: route != null,
                      onTap: route == null ? null : () => context.push(route),
                      leading: Icon(icon),
                      title: Text(title),
                      subtitle: milestone == null
                          ? null
                          : Text(l10n.comingIn(milestone)),
                      trailing: route == null
                          ? null
                          : const Icon(LucideIcons.chevronRight),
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
