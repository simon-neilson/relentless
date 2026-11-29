import 'package:flutter/widgets.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';

/// The bottom-bar tabs, in order (SPEC §7.3), with their icons (DESIGN.md §7).
enum AppTab {
  today(AppRoutes.today, LucideIcons.sun, milestone: 'M6'),
  log(AppRoutes.log, LucideIcons.messageCircle, milestone: 'M4'),
  train(AppRoutes.train, LucideIcons.dumbbell, milestone: 'M7'),
  trends(AppRoutes.trends, LucideIcons.trendingUp, milestone: 'M6'),
  coach(AppRoutes.coach, LucideIcons.sparkles, milestone: 'M8');

  const AppTab(this.path, this.icon, {required this.milestone});

  final String path;
  final IconData icon;

  /// The milestone that builds this tab (SPEC §13), shown on its placeholder.
  final String milestone;

  String label(AppLocalizations l10n) => switch (this) {
    today => l10n.tabToday,
    log => l10n.tabLog,
    train => l10n.tabTrain,
    trends => l10n.tabTrends,
    coach => l10n.tabCoach,
  };

  /// What the tab will hold, until it's built.
  String placeholder(AppLocalizations l10n) => switch (this) {
    today => l10n.todayPlaceholder,
    log => l10n.logPlaceholder,
    train => l10n.trainPlaceholder,
    trends => l10n.trendsPlaceholder,
    coach => l10n.coachPlaceholder,
  };
}
