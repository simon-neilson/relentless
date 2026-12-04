import 'package:flutter/widgets.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';

/// The bottom-bar tabs (SPEC §7.3), with their icons (DESIGN.md §7). Which
/// show, and in what order, depends on the layout (see AppShell).
enum AppTab {
  today(AppRoutes.today, LucideIcons.sun, milestone: 'M6'),
  log(AppRoutes.log, LucideIcons.messageCircle, milestone: 'M4'),
  train(AppRoutes.train, LucideIcons.dumbbell, milestone: 'M7'),
  trends(AppRoutes.trends, LucideIcons.trendingUp, milestone: 'M6'),
  coach(AppRoutes.coach, LucideIcons.sparkles, milestone: 'M8'),

  /// In the Goals layout only (D51). Last, so the other branches keep their
  /// places.
  goals(AppRoutes.goals, LucideIcons.target, milestone: 'M14'),

  /// For a manager only (FR-SHR-06). Last, so the other branches keep their
  /// places.
  people(AppRoutes.people, LucideIcons.users, milestone: 'M21');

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
    goals => l10n.tabGoals,
    people => l10n.peopleTitle,
  };

  /// What the tab will hold, until it's built.
  String placeholder(AppLocalizations l10n) => switch (this) {
    today => l10n.todayPlaceholder,
    log => l10n.logPlaceholder,
    train => l10n.trainPlaceholder,
    trends => l10n.trendsPlaceholder,
    coach => l10n.coachPlaceholder,
    goals => l10n.goalsPlaceholder,
    people => l10n.peopleTitle,
  };
}
