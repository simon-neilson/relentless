import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';

import '../../l10n/app_localizations.dart';
import 'goal_animations.dart';
import 'tour_animations.dart';
import 'tour_scenes.dart';

/// The welcome tour's steps, in order (FR-ACC-08, D81). The copy is in
/// lib/l10n/app_en.arb.
///
/// Goals, how they're going and devices come first: what works with no
/// typing. Then, as depth, sets, the watch and food, each its own step. It
/// closes on the coach, the week's recap and privacy.
///
/// Each step can be switched off here, so the tour only shows what's built.
/// [sets] and [watch] are about the starter category setup offers for
/// training (session-categories.yml, `setup: true`): switch them with it.
/// When another category is offered at setup, give it a step here too.
enum TourStep {
  welcome(enabled: true),
  goals(enabled: true),
  gettingThere(enabled: true),
  devices(enabled: true),
  sets(enabled: true),
  // The watch app runs on Android watches only (§4.27).
  watch(enabled: true, androidOnly: true),
  food(enabled: true),
  coach(enabled: true),
  week(enabled: true),
  privacy(enabled: true);

  const TourStep({required this.enabled, this.androidOnly = false});

  final bool enabled;

  /// Shown only where there's an app for it: the watch app on Android.
  final bool androidOnly;

  static List<TourStep> get shown => [
    for (final step in values)
      if (step.enabled &&
          (!step.androidOnly ||
              defaultTargetPlatform == TargetPlatform.android))
        step,
  ];

  String title(AppLocalizations l10n) => switch (this) {
    welcome => l10n.tourWelcomeTitle,
    goals => l10n.tourGoalsTitle,
    gettingThere => l10n.tourGettingThereTitle,
    devices => l10n.tourDevicesTitle,
    sets => l10n.tourSetsTitle,
    watch => l10n.tourWatchTitle,
    food => l10n.tourFoodTitle,
    coach => l10n.tourCoachTitle,
    week => l10n.tourWeekTitle,
    privacy => l10n.tourPrivacyTitle,
  };

  String body(AppLocalizations l10n) => switch (this) {
    welcome => l10n.tourWelcomeBody,
    goals => l10n.tourGoalsBody,
    gettingThere => l10n.tourGettingThereBody,
    devices => l10n.tourDevicesBody,
    sets => l10n.tourSetsBody,
    watch => l10n.tourWatchBody,
    food => l10n.tourFoodBody,
    coach => l10n.tourCoachBody,
    week => l10n.tourWeekBody,
    privacy => l10n.tourPrivacyBody,
  };

  /// The step's looping animation, built from the app's own components.
  Widget animation() => switch (this) {
    welcome => const WelcomeAnimation(),
    goals => const GoalStartAnimation(),
    gettingThere => const GoalProgressAnimation(),
    devices => const DevicesScene(),
    sets => const SetsScene(),
    watch => const WatchScene(),
    food => const FoodScene(),
    coach => const CoachScene(),
    week => const WeekScene(),
    privacy => const LockAnimation(),
  };
}
