import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../auth/demo_account.dart';
import '../coach/coverage.dart';
import '../money/money_data.dart';
import '../problems/something_off_sheet.dart';
import '../problems/something_off_tab.dart';
import '../settings/advanced_tools.dart';

/// Profile, opened from the avatar (SPEC §7.3): your details, your coach,
/// settings, data and privacy, and usage. Some are placeholders until their
/// milestones. Your coach shows how much of your context is covered
/// (FR-INT-05).
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Shown once it loads; Profile stays usable without it.
    final overall = ref.watch(overallCoverageProvider).value;
    // Usage and the probe are the owner's tools (app review, recommendation
    // 6): shown only with Settings → Advanced → Show advanced tools.
    final advanced = ref.watch(advancedToolsProvider);
    final demo = ref.watch(demoAccountProvider);
    // Each row opens its screen, or says which milestone builds it.
    final rows =
        <(IconData, String, {String? route, String? milestone, int? coverage})>[
          (
            LucideIcons.userRound,
            l10n.profileYourDetails,
            route: AppRoutes.profileDetails,
            milestone: null,
            coverage: null,
          ),
          (
            LucideIcons.sparkles,
            l10n.profileYourCoach,
            route: AppRoutes.yourCoach,
            milestone: null,
            coverage: overall,
          ),
          if (ref.watch(moneyOnProvider))
            (
              LucideIcons.wallet,
              l10n.moneyTitle,
              route: AppRoutes.money,
              milestone: null,
              coverage: null,
            ),
          (
            LucideIcons.settings,
            l10n.profileSettingsTitle,
            route: AppRoutes.settings,
            milestone: null,
            coverage: null,
          ),
          (
            LucideIcons.shieldCheck,
            l10n.profileDataPrivacy,
            route: AppRoutes.dataPrivacy,
            milestone: null,
            coverage: null,
          ),
          if (advanced) ...[
            (
              LucideIcons.chartColumn,
              l10n.profileUsage,
              route: AppRoutes.usage,
              milestone: null,
              coverage: null,
            ),
            if (!demo)
              (
                LucideIcons.heartPulse,
                l10n.profileHealthConnectProbe,
                route: AppRoutes.healthConnectProbe,
                milestone: null,
                coverage: null,
              ),
          ],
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
          ).clearSystemBar(context),
          children: [
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final (
                        index,
                        (icon, title, :route, :milestone, :coverage),
                      )
                      in rows.indexed) ...[
                    if (index > 0) const Divider(height: 1),
                    ListTile(
                      enabled: route != null,
                      onTap: route == null
                          ? null
                          : () async {
                              await context.push(route);
                              // Coverage may have changed in Your coach.
                              ref.invalidate(overallCoverageProvider);
                            },
                      leading: Icon(icon),
                      title: Text(title),
                      subtitle: switch ((milestone, coverage)) {
                        (final milestone?, _) => Text(l10n.comingIn(milestone)),
                        (null, final coverage?) => Padding(
                          padding: const EdgeInsets.only(top: TokenSpace.s4),
                          child: Row(
                            children: [
                              SizedBox(width: 56, child: CoverageBar(coverage)),
                              const SizedBox(width: TokenSpace.s8),
                              Flexible(
                                child: Text(l10n.profileCoverage(coverage)),
                              ),
                            ],
                          ),
                        ),
                        _ => null,
                      },
                      trailing: route == null
                          ? null
                          : const Icon(LucideIcons.chevronRight),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s16),
            // Here as well as the tab on every screen, which can be turned
            // off (FR-ADM-16).
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  ListTile(
                    leading: const Icon(LucideIcons.messageSquareWarning),
                    title: Text(l10n.somethingOffRow),
                    subtitle: Text(l10n.somethingOffRowSubtitle),
                    onTap: () => showSomethingOff(context),
                  ),
                  SwitchListTile(
                    title: Text(l10n.somethingOffTabSetting),
                    subtitle: Text(l10n.somethingOffTabSettingSubtitle),
                    value: ref.watch(somethingOffTabShownProvider),
                    onChanged: (shown) => unawaited(
                      ref
                          .read(somethingOffTabShownProvider.notifier)
                          .set(shown),
                    ),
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
