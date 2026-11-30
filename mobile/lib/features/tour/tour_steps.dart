import 'package:flutter/widgets.dart';

import '../../l10n/app_localizations.dart';
import '../../ui/brand_mark.dart';
import 'interview_animation.dart';
import 'numbers_animation.dart';
import 'tour_animations.dart';

/// The welcome tour's steps, in order (FR-ACC-08). The copy is in
/// lib/l10n/app_en.arb.
///
/// Each step can be switched off here. Steps about features that haven't
/// shipped stay off until their milestone lands, so the tour only shows what's
/// built (SPEC §13, M2).
enum TourStep {
  welcome(enabled: true),
  logInSeconds(enabled: false), // M4
  neverBlank(enabled: false), // M4
  train(enabled: false), // M7
  watch(enabled: false), // M5
  numbers(enabled: true), // M6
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
    logInSeconds => l10n.tourLogTitle,
    neverBlank => l10n.tourNeverBlankTitle,
    train => l10n.tourTrainTitle,
    watch => l10n.tourWatchTitle,
    numbers => l10n.tourNumbersTitle,
    coach => l10n.tourCoachTitle,
    privacy => l10n.tourPrivacyTitle,
  };

  String body(AppLocalizations l10n) => switch (this) {
    welcome => l10n.tourWelcomeBody,
    logInSeconds => l10n.tourLogBody,
    neverBlank => l10n.tourNeverBlankBody,
    train => l10n.tourTrainBody,
    watch => l10n.tourWatchBody,
    numbers => l10n.tourNumbersBody,
    coach => l10n.tourCoachBody,
    privacy => l10n.tourPrivacyBody,
  };

  /// The step's looping animation, built from the app's own components.
  Widget animation() => switch (this) {
    welcome => const WelcomeAnimation(),
    privacy => const LockAnimation(),
    numbers => const NumbersAnimation(),
    coach => const InterviewAnimation(),
    // Each of these gets its animation with its milestone, built from that
    // milestone's real components and sample data.
    logInSeconds || neverBlank || train || watch => const BrandRing(),
  };
}
