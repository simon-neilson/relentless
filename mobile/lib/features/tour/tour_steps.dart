import 'package:flutter/widgets.dart';

import '../../l10n/app_localizations.dart';
import '../../ui/brand_mark.dart';
import 'goal_animations.dart';
import 'interview_animation.dart';
import 'numbers_animation.dart';
import 'tour_animations.dart';

/// The welcome tour's steps, in order (FR-ACC-08). The copy is in
/// lib/l10n/app_en.arb.
///
/// Devices and goals come first (D50): the tour sells what works with no
/// typing, and hand logging and training are one step, offered as depth.
/// Each step can be switched off here, so the tour only shows what's built
/// (SPEC §13).
enum TourStep {
  welcome(enabled: true),
  devices(enabled: true),
  goalsFromNumbers(enabled: true),
  gettingThere(enabled: true),
  numbers(enabled: true),
  addMore(enabled: true),
  // Says Relentless interviews you to gather what it needs (O1).
  coach(enabled: true),
  privacy(enabled: true);

  const TourStep({required this.enabled});

  final bool enabled;

  static List<TourStep> get shown => [
    for (final step in values)
      if (step.enabled) step,
  ];

  String title(AppLocalizations l10n) => switch (this) {
    welcome => l10n.tourWelcomeTitle,
    devices => l10n.tourDevicesTitle,
    goalsFromNumbers => l10n.tourGoalsTitle,
    gettingThere => l10n.tourGettingThereTitle,
    numbers => l10n.tourNumbersTitle,
    addMore => l10n.tourAddMoreTitle,
    coach => l10n.tourCoachTitle,
    privacy => l10n.tourPrivacyTitle,
  };

  String body(AppLocalizations l10n) => switch (this) {
    welcome => l10n.tourWelcomeBody,
    devices => l10n.tourDevicesBody,
    goalsFromNumbers => l10n.tourGoalsBody,
    gettingThere => l10n.tourGettingThereBody,
    numbers => l10n.tourNumbersBody,
    addMore => l10n.tourAddMoreBody,
    coach => l10n.tourCoachBody,
    privacy => l10n.tourPrivacyBody,
  };

  /// The step's looping animation, built from the app's own components.
  Widget animation() => switch (this) {
    welcome => const WelcomeAnimation(),
    goalsFromNumbers => const GoalStartAnimation(),
    gettingThere => const GoalProgressAnimation(),
    // INTEGRATION(tour): the spec's animation here is a goal's Show the
    // working opening; switch to it once goals have their working sheet.
    numbers => const NumbersAnimation(),
    coach => const InterviewAnimation(),
    privacy => const LockAnimation(),
    // INTEGRATION(tour): device metrics flowing onto Today, and a spoken
    // sentence turning into entries, built from the real components.
    devices || addMore => const BrandRing(),
  };
}
